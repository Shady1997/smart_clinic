#!/usr/bin/env python3
"""
Builds the Postman collection from the API's own source code, so it always matches the code.

    python3 scripts/postman/generate.py

Writes into postman/:
  Smart-Clinic-API.postman_collection.json      every endpoint, grouped by area, with example bodies
  Smart-Clinic-Local.postman_environment.json   http://localhost:8080 (Docker on this machine)
  Smart-Clinic-Public.postman_environment.json  https://<your APP_DOMAIN> (ngrok, cloud or Kubernetes)

Re-run it after adding or changing endpoints. Needs only Python 3.
"""
import json
import re
import sys
import uuid
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "backend/smart-clinic-api/src/main/java"
OUT = ROOT / "postman"

# ───────────────────────────── reading the Java source ─────────────────────────────


def strip_comments_keep_javadoc(text):
    # Line comments would confuse the parser; javadoc (/** */) is kept for descriptions.
    text = re.sub(r"/\*(?!\*)[\s\S]*?\*/", "", text)
    return re.sub(r"(?<![:\"'])//[^\n]*", "", text)


def balanced(text, i, open_ch="(", close_ch=")"):
    """text[i] == open_ch → index just after the matching close_ch (ignores brackets inside strings)."""
    depth, j, in_str = 0, i, None
    while j < len(text):
        c = text[j]
        if in_str:
            if c == "\\":
                j += 2
                continue
            if c == in_str:
                in_str = None
        elif c in "\"'":
            in_str = c
        elif c == open_ch:
            depth += 1
        elif c == close_ch:
            depth -= 1
            if depth == 0:
                return j + 1
        j += 1
    return len(text)


def split_top(text, sep=","):
    parts, depth, cur, in_str = [], 0, "", None
    for idx, c in enumerate(text):
        if in_str:
            cur += c
            if c == in_str and text[idx - 1] != "\\":
                in_str = None
            continue
        if c in "\"'":
            in_str = c
        elif c in "(<{[":
            depth += 1
        elif c in ")>}]":
            depth -= 1
        if c == sep and depth == 0:
            parts.append(cur)
            cur = ""
        else:
            cur += c
    if cur.strip():
        parts.append(cur)
    return parts


def strip_annotations(text):
    """Removes annotations, returns (text_without, list of (name, args))."""
    found, out, i = [], "", 0
    while i < len(text):
        m = re.match(r"@([\w.]+)\s*", text[i:])
        if m:
            name = m.group(1).split(".")[-1]
            i += m.end()
            args = ""
            if i < len(text) and text[i] == "(":
                end = balanced(text, i)
                args = text[i + 1:end - 1]
                i = end
            found.append((name, args))
        else:
            out += text[i]
            i += 1
    return out.strip(), found


def annotation_value(args, key="value"):
    """The string(s) of value=/path= or the first positional argument of an annotation."""
    if not args.strip():
        return [""]
    m = re.search(rf"\b(?:{key}|path)\s*=\s*(\{{[^}}]*\}}|\"[^\"]*\")", args)
    raw = m.group(1) if m else split_top(args)[0].strip()
    if "=" in raw.split('"')[0] and not raw.startswith(("{", '"')):
        return [""]
    return re.findall(r"\"([^\"]*)\"", raw) or [""]


records = {}   # name → list of (type, name)
classes = {}   # name → list of (type, name)  (plain DTO/document classes used as bodies)
enums = {}     # name → [constants]
controllers = []

java_files = sorted(SRC.rglob("*.java"))
for f in java_files:
    text = strip_comments_keep_javadoc(f.read_text(encoding="utf-8"))
    for m in re.finditer(r"\brecord\s+(\w+)\s*(?:<[^>]*>)?\s*\(", text):
        end = balanced(text, m.end() - 1)
        comps = []
        for part in split_top(text[m.end():end - 1]):
            plain, _ = strip_annotations(part)
            plain = re.sub(r"\bfinal\s+", "", plain).strip()
            mm = re.match(r"(.+?)\s+(\w+)$", plain, re.S)
            if mm:
                comps.append((re.sub(r"\s+", "", mm.group(1)), mm.group(2)))
        records.setdefault(m.group(1), comps)
    for m in re.finditer(r"\benum\s+(\w+)\s*(?:implements[^{]*)?\{", text):
        body = text[m.end():balanced(text, m.end() - 1, "{", "}") - 1]
        consts = re.findall(r"^\s*([A-Z][A-Z0-9_]*)\s*(?:\(|,|;|$)", body.split(";")[0], re.M)
        enums.setdefault(m.group(1), consts)
    for m in re.finditer(r"\bclass\s+(\w+)\b[^{]*\{", text):
        body_end = balanced(text, m.end() - 1, "{", "}")
        body = text[m.end():body_end]
        fields = re.findall(r"^\s{4}(?:@[\w.]+(?:\([^)]*\))?\s+)*(?:private|protected)\s+(?!static)([\w.<>, ?\[\]]+?)\s+(\w+)\s*(?:=[^;]*)?;", body, re.M)
        if fields:
            classes.setdefault(m.group(1), [(re.sub(r"\s+", "", t), n) for t, n in fields])
    if re.search(r"@RestController\b", text):
        controllers.append((f, text))

# ───────────────────────────── example values ─────────────────────────────

AUTH_BODY = [False]  # bodies of sign-up/sign-in use the environment's email
ENV_IDS = {"patientId", "appointmentId", "doctorId", "clinicId", "organizationId", "invoiceId", "userId"}
BASE_SKIP = {"id", "schemaVersion", "createdAt", "updatedAt", "createdBy", "updatedBy", "version", "organizationId", "clinicId"}


def example(type_, name="", depth=0, seen=()):
    t = type_.replace("java.util.", "").replace("java.time.", "")
    gen = re.match(r"(\w+)<(.+)>$", t)
    lname = name.lower()
    if gen:
        outer, inner = gen.group(1), gen.group(2)
        if outer in ("List", "Set", "Collection", "Iterable"):
            v = example(inner, name.rstrip("s"), depth + 1, seen)
            return [] if v is None else [v]
        if outer == "Map":
            return {}
        if outer == "Optional":
            return example(inner, name, depth, seen)
        t = outer
    if t.endswith("[]"):
        return [example(t[:-2], name, depth + 1, seen)]
    if t == "String":
        if name in ENV_IDS:
            return "{{%s}}" % name
        if lname.endswith("id") or lname.endswith("ids"):
            return ""
        if "email" in lname:
            return "{{email}}" if AUTH_BODY[0] else "patient@example.com"
        if "password" in lname:
            return "{{password}}"
        if "phone" in lname or "mobile" in lname:
            return "+201001234567"
        if lname in ("language", "preferredlanguage", "defaultlanguage", "locale", "lang"):
            return "ar"
        if "countrycode" in lname or lname == "country":
            return "EG"
        if "currency" in lname:
            return "EGP"
        if "timezone" in lname:
            return "Africa/Cairo"
        if lname in ("dateofbirth", "birthdate"):
            return "1990-05-15"
        if "specialty" in lname:
            return "GENERAL_PRACTICE"
        if lname.endswith("date") or lname in ("from", "to", "day"):
            return "2026-12-20"
        if "time" in lname:
            return "09:00"
        if "url" in lname or "website" in lname:
            return "https://example.com"
        if "code" in lname:
            return "CODE"
        if lname in ("name", "displayname", "fullname", "patientname"):
            return "Test Name"
        return ""
    if t in ("int", "Integer", "short", "Short"):
        return 1
    if t in ("long", "Long"):
        return 10000 if "minor" in lname or "amount" in lname or "price" in lname else 1
    if t in ("double", "Double", "float", "Float", "BigDecimal"):
        return 1.0
    if t in ("boolean", "Boolean"):
        return False
    if t == "LocalDate":
        return "2026-12-20"
    if t in ("Instant", "OffsetDateTime", "ZonedDateTime"):
        return "2026-12-20T09:00:00Z"
    if t == "LocalDateTime":
        return "2026-12-20T09:00:00"
    if t == "LocalTime":
        return "09:00"
    if t in ("Duration",):
        return "PT30M"
    if t in ("YearMonth",):
        return "2026-12"
    if t in ("UUID",):
        return str(uuid.UUID(int=0))
    if t in ("Object", "JsonNode", "ObjectNode"):
        return {}
    simple = t.split(".")[-1]
    if simple in enums:
        return enums[simple][0] if enums[simple] else ""
    if depth >= 3 or simple in seen:
        return {} if simple in records or simple in classes else None
    comps = records.get(simple) or classes.get(simple)
    if comps:
        obj = {}
        for ct, cn in comps:
            if simple in classes and simple not in records and cn in BASE_SKIP:
                continue
            obj[cn] = example(ct, cn, depth + 1, seen + (simple,))
        return obj
    return None

# ───────────────────────────── endpoints ─────────────────────────────

MAPPING = re.compile(r"@(Get|Post|Put|Patch|Delete|Request)Mapping\b")
FOLDER_NAMES = {
    "identity": "Auth & account", "sso": "Auth & account", "tenancy": "Organizations & clinics",
    "authorization": "Roles & permissions", "patients": "Patients", "appointments": "Appointments",
    "reception": "Reception & queue", "clinical": "Clinical", "labs": "Lab", "charting": "Charts (dental, growth, vaccines)",
    "prescriptions": "Prescriptions", "documents": "Documents", "invoicing": "Invoices", "cash": "Cash & services",
    "payments": "Payments", "billing": "Subscription billing", "inventory": "Inventory", "purchasing": "Inventory",
    "insurance": "Insurance", "reports": "Reports", "ai": "AI", "history": "AI", "chat": "Chat & calls",
    "notifications": "Notifications", "profiles": "Public pages & profiles", "website": "Clinic website",
    "followups": "Follow-ups", "tasks": "Tasks", "integrations": "Integrations (API keys, webhooks)",
    "fhir": "Integration API (API key)", "dicom": "DICOM", "breakglass": "Emergency access",
    "platform": "Platform admin & support", "admin": "Platform admin & support", "knowledge": "Knowledge base",
    "intelligence": "Clinic intelligence", "referrals": "Referrals", "voice": "Voice assistant",
    "privacy": "Privacy & data export", "audit": "Audit", "loyalty": "Loyalty", "reviews": "Reviews",
    "automations": "Automations", "intake": "Intake forms", "templates": "Templates", "family": "Family accounts",
    "whatsapp": "WhatsApp", "medications": "Medications", "ops": "Operations", "realtime": "Realtime",
    "summary": "Clinical", "automation": "Automations", "cashdesk": "Cash & services", "catalog": "Cash & services",
    "followup": "Follow-ups", "specialty": "Specialty templates", "surveys": "Surveys & reviews", "staff": "Staff", "doctors": "Doctors", "imports": "Import", "importing": "Import",
}
PATH_ENV = {"patientId": "patientId", "appointmentId": "appointmentId", "doctorId": "doctorId",
            "clinicId": "clinicId", "organizationId": "organizationId", "orgId": "organizationId",
            "invoiceId": "invoiceId", "slug": "clinicSlug"}


def folder_for(path_file, url):
    if url.startswith("/api/integration") or url.startswith("/fhir"):
        return "Integration API (API key)"
    if "/admin/" in url or url.startswith("/api/v1/admin"):
        return "Platform admin & support"
    parts = path_file.relative_to(SRC / "com/smartclinic").parts[:-1]
    for p in reversed(parts):
        if p in FOLDER_NAMES and p not in ("web", "service"):
            return FOLDER_NAMES[p]
    return (parts[0].replace("-", " ").capitalize() if parts else "Other")


def javadoc_before(text, pos):
    head = text[:pos]
    cut = max(head.rfind(";"), head.rfind("}"), head.rfind("{"))
    seg = head[cut + 1:]
    m = re.search(r"/\*\*([\s\S]*?)\*/", seg)
    if not m:
        return ""
    lines = [re.sub(r"^\s*\*\s?", "", l).rstrip() for l in m.group(1).splitlines()]
    return re.sub(r"\{@\w+\s+([^}]*)\}", r"\1", " ".join(l for l in lines if l).strip())


endpoints = []
for f, text in controllers:
    cls = re.search(r"\bclass\s+\w+", text)
    pre = text[:cls.start()] if cls else ""
    prefixes = [""]
    cm = re.search(r"@RequestMapping\s*\(", pre)
    if cm:
        prefixes = annotation_value(pre[cm.end():balanced(pre, cm.end() - 1) - 1])
    body = text[cls.end():] if cls else text
    offset = cls.end() if cls else 0
    for m in MAPPING.finditer(body):
        kind = m.group(1)
        i = m.end()
        args = ""
        if i < len(body) and body[i] == "(":
            end = balanced(body, i)
            args = body[i + 1:end - 1]
            i = end
        if kind == "Request":
            mm = re.search(r"method\s*=\s*\{?\s*RequestMethod\.(\w+)", args)
            if not mm:
                continue
            http = mm.group(1)
        else:
            http = kind.upper()
        # Other annotations up to the method signature.
        perms, j = [], i
        while True:
            ws = re.match(r"\s*@([\w.]+)\s*", body[j:])
            if not ws:
                break
            j += ws.end()
            aname, aargs = ws.group(1), ""
            if j < len(body) and body[j] == "(":
                e = balanced(body, j)
                aargs = body[j + 1:e - 1]
                j = e
            if aname.endswith("RequiresPermission"):
                perms += re.findall(r"Permission\.(\w+)", aargs)
        paren = body.find("(", j)
        sig_head = body[j:paren]
        if "class " in sig_head or "record " in sig_head:
            continue
        params_end = balanced(body, paren)
        params = body[paren + 1:params_end - 1]
        query, path_vars, body_type, multipart, headers = [], [], None, [], []
        for p in split_top(params):
            plain, anns = strip_annotations(p)
            tm = re.match(r"(.+?)\s+(\w+)$", re.sub(r"\bfinal\s+", "", plain).strip(), re.S)
            if not tm:
                continue
            ptype, pname = re.sub(r"\s+", "", tm.group(1)), tm.group(2)
            names = {a for a, _ in anns}
            argmap = dict(anns)
            if "RequestBody" in names:
                body_type = ptype
            elif "PathVariable" in names:
                v = annotation_value(argmap["PathVariable"], "name")[0] or pname
                path_vars.append(v)
            elif "RequestPart" in names or ptype.endswith("MultipartFile") or ptype.endswith("MultipartFile[]") or "List<MultipartFile>" in ptype:
                key = "RequestPart" if "RequestPart" in names else "RequestParam"
                v = (annotation_value(argmap.get(key, ""), "name")[0] if key in argmap else "") or pname
                multipart.append((v, "file" if "MultipartFile" in ptype else "text"))
            elif "RequestParam" in names:
                a = argmap["RequestParam"]
                v = annotation_value(a, "name")[0] or pname
                required = "required = false" not in a.replace(" ", "").replace("required=false", "required = false") and "defaultValue" not in a
                if "required=false" in a.replace(" ", ""):
                    required = False
                query.append((v, ptype, required))
            elif "RequestHeader" in names:
                v = annotation_value(argmap["RequestHeader"], "name")[0] or pname
                headers.append(v)
        method_paths = annotation_value(args)
        doc = javadoc_before(body, m.start())
        for pre_path in prefixes:
            for mp in method_paths:
                url = (pre_path.rstrip("/") + ("/" + mp.lstrip("/") if mp else "")) or "/"
                endpoints.append(dict(file=f, http=http, url=url, query=query, path_vars=path_vars, body=body_type,
                                      multipart=multipart, headers=headers, perms=perms, doc=doc,
                                      name=re.findall(r"(\w+)\s*$", sig_head.strip())[0] if sig_head.strip() else "call"))

# ───────────────────────────── Postman objects ─────────────────────────────


def human(name):
    s = re.sub(r"(?<!^)(?=[A-Z])", " ", name).lower()
    return s[:1].upper() + s[1:]


def postman_url(url, query):
    segs = []
    for s in url.strip("/").split("/"):
        mm = re.fullmatch(r"\{(\w+)(?::[^}]*)?\}", s)
        segs.append(":" + mm.group(1) if mm else s)
    variables = []
    for s in segs:
        if s.startswith(":"):
            v = s[1:]
            variables.append({"key": v, "value": "{{%s}}" % PATH_ENV[v] if v in PATH_ENV else ""})
    q = []
    for qn, qt, req in query:
        val = example(qt, qn)
        if isinstance(val, (list, dict)) or val is None:
            val = ""
        q.append({"key": qn, "value": str(val).lower() if isinstance(val, bool) else str(val), "disabled": not req})
    raw = "{{baseUrl}}/" + "/".join(segs)
    if q:
        raw += "?" + "&".join(f"{x['key']}={x['value']}" for x in q if not x["disabled"])
    out = {"raw": raw, "host": ["{{baseUrl}}"], "path": segs}
    if q:
        out["query"] = q
    if variables:
        out["variable"] = variables
    return out


SCRIPTS = {
    ("POST", "/api/v1/auth/login"): [
        "const r = pm.response.json();",
        "if (r.success && r.data) {",
        "  if (r.data.accessToken) { pm.environment.set('accessToken', r.data.accessToken); }",
        "  if (r.data.mfaRequired) { pm.environment.set('mfaToken', r.data.mfaToken); console.log('Two-step verification: run \"Auth & account / Mfa verify\" with your code.'); }",
        "}",
        "pm.test('signed in', () => pm.expect(r.success).to.be.true);",
    ],
    ("POST", "/api/v1/auth/mfa/verify"): [
        "const r = pm.response.json();",
        "if (r.success && r.data && r.data.accessToken) pm.environment.set('accessToken', r.data.accessToken);",
    ],
    ("POST", "/api/v1/auth/refresh"): [
        "const r = pm.response.json();",
        "if (r.success && r.data && r.data.accessToken) pm.environment.set('accessToken', r.data.accessToken);",
    ],
    ("GET", "/api/v1/tenancy/workspaces"): [
        "const r = pm.response.json();",
        "const ws = (r.data || [])[0];",
        "if (ws) {",
        "  pm.environment.set('organizationId', ws.organization.id);",
        "  const c = (ws.clinics || []).find(x => (x.roles || []).length) || (ws.clinics || [])[0];",
        "  if (c) pm.environment.set('clinicId', c.clinic.id);",
        "  console.log('Workspace selected:', ws.organization.name, c ? c.clinic.name : '');",
        "}",
    ],
    ("POST", "/api/v1/organizations"): [
        "const r = pm.response.json();",
        "if (r.success && r.data) {",
        "  pm.environment.set('organizationId', r.data.organization.id);",
        "  if (r.data.clinics && r.data.clinics[0]) pm.environment.set('clinicId', r.data.clinics[0].clinic.id);",
        "}",
    ],
    ("POST", "/api/v1/patients"): [
        "const r = pm.response.json();",
        "if (r.success && r.data && r.data.id) pm.environment.set('patientId', r.data.id);",
    ],
    ("POST", "/api/v1/appointments"): [
        "const r = pm.response.json();",
        "if (r.success && r.data && r.data.id) pm.environment.set('appointmentId', r.data.id);",
    ],
}

NO_AUTH_PREFIXES = ("/api/v1/public", "/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/refresh",
                    "/api/v1/auth/verify-email", "/api/v1/auth/forgot-password", "/api/v1/auth/reset-password",
                    "/api/v1/directory", "/api/v1/webhooks", "/fhir/r4/metadata", "/actuator")


def item_for(ep):
    url = ep["url"]
    headers = [{"key": h, "value": "", "disabled": True} for h in ep["headers"] if h not in ("X-Organization-Id", "X-Clinic-Id", "Authorization")]
    req = {"method": ep["http"], "header": headers, "url": postman_url(url, ep["query"])}
    desc = []
    if ep["doc"]:
        desc.append(ep["doc"])
    if ep["perms"]:
        desc.append("Needs permission: " + ", ".join(ep["perms"]) + " (send X-Organization-Id / X-Clinic-Id — set automatically from the environment).")
    if desc:
        req["description"] = "\n\n".join(desc)
    if ep["multipart"]:
        req["body"] = {"mode": "formdata", "formdata": [
            {"key": k, "type": t, "src": []} if t == "file" else {"key": k, "type": "text", "value": ""} for k, t in ep["multipart"]]}
    elif ep["body"] and ep["http"] in ("POST", "PUT", "PATCH", "DELETE"):
        AUTH_BODY[0] = url.startswith("/api/v1/auth")
        ex = example(ep["body"], "")
        AUTH_BODY[0] = False
        req["body"] = {"mode": "raw", "raw": json.dumps(ex if ex is not None else {}, indent=2, ensure_ascii=False),
                       "options": {"raw": {"language": "json"}}}
        req["header"].append({"key": "Content-Type", "value": "application/json"})
    if url.startswith(NO_AUTH_PREFIXES):
        req["auth"] = {"type": "noauth"}
    item = {"name": f"{human(ep['name'])}  ·  {ep['http']} {url.replace('/api/v1', '')}", "request": req}
    script = SCRIPTS.get((ep["http"], url))
    if script:
        item["event"] = [{"listen": "test", "script": {"type": "text/javascript", "exec": script}}]
    return item


seen_keys, folders = set(), defaultdict(list)
for ep in endpoints:
    key = (ep["http"], ep["url"])
    if key in seen_keys:
        continue
    seen_keys.add(key)
    folders[folder_for(ep["file"], ep["url"])].append(ep)

ORDER = ["Auth & account", "Organizations & clinics", "Roles & permissions", "Patients", "Appointments", "Reception & queue"]


def folder_sort(name):
    return (ORDER.index(name) if name in ORDER else len(ORDER), name)


def ep_sort(ep):
    order = {"POST": 1, "GET": 0, "PUT": 2, "PATCH": 3, "DELETE": 4}
    if ep["url"] == "/api/v1/auth/register":
        return (-3, "")
    if ep["url"] == "/api/v1/auth/login":
        return (-2, "")
    if ep["url"] == "/api/v1/tenancy/workspaces":
        return (-1, "")
    return (0, ep["url"], order.get(ep["http"], 9))


items = []
for name in sorted(folders, key=folder_sort):
    eps = sorted(folders[name], key=ep_sort)
    folder = {"name": name, "item": [item_for(e) for e in eps]}
    if name == "Integration API (API key)":
        folder["auth"] = {"type": "apikey", "apikey": [{"key": "key", "value": "X-Api-Key", "type": "string"},
                                                        {"key": "value", "value": "{{apiKey}}", "type": "string"},
                                                        {"key": "in", "value": "header", "type": "string"}]}
        folder["description"] = "External systems call these with an API key made in Settings → Integrations (put it in the apiKey variable)."
    items.append(folder)

PRE_REQUEST = [
    "// Sends the selected organization and clinic (and language) with every request, like the web app does.",
    "const org = pm.environment.get('organizationId');",
    "const clinic = pm.environment.get('clinicId');",
    "if (org && !pm.request.headers.has('X-Organization-Id')) pm.request.headers.add({ key: 'X-Organization-Id', value: org });",
    "if (clinic && !pm.request.headers.has('X-Clinic-Id')) pm.request.headers.add({ key: 'X-Clinic-Id', value: clinic });",
    "if (!pm.request.headers.has('Accept-Language')) pm.request.headers.add({ key: 'Accept-Language', value: pm.environment.get('language') || 'ar' });",
    "// ngrok free domains show a warning page to unknown clients; this header skips it.",
    "pm.request.headers.upsert({ key: 'ngrok-skip-browser-warning', value: 'true' });",
]

collection = {
    "info": {
        "_postman_id": str(uuid.uuid5(uuid.NAMESPACE_URL, "smart-clinic-api")),
        "name": "Smart Clinic API",
        "description": (
            "Every endpoint of the Smart Clinic API, generated from the source code by scripts/postman/generate.py.\n\n"
            "Start here:\n"
            "1. Import this collection and an environment (Local or Public), and select the environment.\n"
            "2. Set email and password in the environment (or run Auth & account → Register first).\n"
            "3. Run Auth & account → Login: the access token is saved automatically.\n"
            "4. Run Organizations & clinics → Workspaces: your organization and clinic are saved and then sent with "
            "every request as X-Organization-Id / X-Clinic-Id.\n"
            "5. Creating a patient or an appointment saves its id (patientId, appointmentId) for the next requests.\n\n"
            "The access token lasts 15 minutes: run Login again (Refresh needs the browser cookie that Login sets; "
            "Postman keeps it per domain).\n"
            "Every response is {success, data, error: {code, message}, meta: {requestId}}."
        ),
        "schema": "https://schema.getpostman.com/json/collection/v2.1.0/collection.json",
    },
    "auth": {"type": "bearer", "bearer": [{"key": "token", "value": "{{accessToken}}", "type": "string"}]},
    "event": [{"listen": "prerequest", "script": {"type": "text/javascript", "exec": PRE_REQUEST}}],
    "item": items,
}


def environment(name, base):
    values = [
        ("baseUrl", base, "default"), ("email", "doctor@example.com", "default"), ("password", "", "secret"),
        ("language", "ar", "default"), ("accessToken", "", "secret"), ("mfaToken", "", "secret"),
        ("organizationId", "", "default"), ("clinicId", "", "default"), ("patientId", "", "default"),
        ("appointmentId", "", "default"), ("doctorId", "", "default"), ("invoiceId", "", "default"),
        ("userId", "", "default"), ("clinicSlug", "", "default"), ("apiKey", "", "secret"),
    ]
    return {
        "id": str(uuid.uuid5(uuid.NAMESPACE_URL, name)), "name": name,
        "values": [{"key": k, "value": v, "type": t, "enabled": True} for k, v, t in values],
        "_postman_variable_scope": "environment",
    }


OUT.mkdir(exist_ok=True)
(OUT / "Smart-Clinic-API.postman_collection.json").write_text(json.dumps(collection, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
(OUT / "Smart-Clinic-Local.postman_environment.json").write_text(
    json.dumps(environment("Smart Clinic — Local (Docker)", "http://localhost:8080"), indent=2) + "\n", encoding="utf-8")
(OUT / "Smart-Clinic-Public.postman_environment.json").write_text(
    json.dumps(environment("Smart Clinic — Public (ngrok / cloud / Kubernetes)", "https://YOUR-APP-DOMAIN"), indent=2) + "\n", encoding="utf-8")

total = sum(len(f["item"]) for f in items)
unparsed = [e for e in endpoints if e["body"] and example(e["body"]) is None]
print(f"{total} requests in {len(items)} folders → postman/")
if unparsed:
    print("No example body for: " + ", ".join(sorted({e['body'] for e in unparsed})), file=sys.stderr)

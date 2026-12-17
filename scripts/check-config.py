#!/usr/bin/env python3
"""
Checks that .env is the ONE place every setting comes from, and checks your own .env for mistakes.

    python3 scripts/check-config.py           # run from the project folder

Project checks (for developers; need no .env):
  * every app setting listed in .env.example really reaches the API under Docker (docker-compose.yml passes it) —
    Kubernetes loads the whole .env, so it needs no list;
  * every setting in .env.example is used somewhere (no dead settings).
Your .env (if there is one):
  * names that no part of the project reads (usually a typo: the setting silently does nothing);
  * true/false settings with another value;
  * paid or optional services switched on without the keys they need.
Never prints a secret value.
"""
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APP_YML = ROOT / "backend/smart-clinic-api/src/main/resources/application.yml"
EXAMPLE = ROOT / ".env.example"
COMPOSE = ROOT / "docker-compose.yml"

# Set by the Docker/Kubernetes files themselves (container wiring), not by you.
WIRING = {
    "MONGODB_URI", "REDIS_HOST", "REDIS_PORT", "CLAMAV_HOST", "CLAMAV_PORT", "STORAGE_TYPE", "STORAGE_LOCAL_ROOT",
    "S3_ENDPOINT", "S3_ACCESS_KEY", "S3_SECRET_KEY", "S3_BUCKET", "S3_REGION", "S3_PATH_STYLE", "S3_CREATE_BUCKET",
    "REALTIME_BROKER", "REALTIME_RELAY_HOST", "REALTIME_RELAY_PORT", "REALTIME_RELAY_LOGIN", "REALTIME_RELAY_PASSCODE",
    "REALTIME_RELAY_VHOST", "TESSERACT_COMMAND", "SHUTDOWN_GRACE", "TRUST_FORWARDED_FOR", "REFRESH_COOKIE_SECURE",
    "ALLOW_UNSAFE_PRODUCTION_CONFIG", "ANTHROPIC_API_KEY",
}
# Keys in .env the local Docker setup deliberately doesn't use (dev keys are built in there; the ngrok/cloud
# overlays and Kubernetes pass these).
DEV_PROFILE_KEYS = {"JWT_SECRET", "FIELD_ENCRYPTION_KEY", "IDENTITY_HMAC_KEY", "PAYMENT_SANDBOX_SECRET"}

RED, YELLOW, GREEN, RESET = ("\033[31m", "\033[33m", "\033[32m", "\033[0m") if sys.stdout.isatty() else ("",) * 4
problems = 0
warnings = 0


def bad(msg):
    global problems
    problems += 1
    print(f"  {RED}✗{RESET} {msg}")


def warn(msg):
    global warnings
    warnings += 1
    print(f"  {YELLOW}!{RESET} {msg}")


def ok(msg):
    print(f"  {GREEN}✓{RESET} {msg}")


def read_env(path):
    values = {}
    for line in path.read_text(encoding="utf-8").replace("\r", "").splitlines():
        m = re.match(r"^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=(.*)$", line)
        if m:
            v = m.group(2).strip()
            if len(v) >= 2 and v[0] == v[-1] and v[0] in "\"'":
                v = v[1:-1]
            values[m.group(1)] = v
    return values


app_vars = set(re.findall(r"\$\{([A-Z][A-Z0-9_]*)", APP_YML.read_text(encoding="utf-8")))
example_text = EXAMPLE.read_text(encoding="utf-8")
example_vars = set(re.findall(r"^#?\s*([A-Z][A-Z0-9_]*)=", example_text, re.M))
compose_text = COMPOSE.read_text(encoding="utf-8")
api_block = re.search(r"^  api:\n(.*?)(?=^  [a-z][\w-]*:\n)", compose_text, re.M | re.S).group(1)
compose_api_vars = set(re.findall(r"^\s{6}([A-Z][A-Z0-9_]*):", api_block, re.M))

# Everything that reads settings: compose files, scripts, Kubernetes, the app.
readers = set(app_vars)
for pattern in ("docker-compose*.yml", "deploy/**/*.sh", "deploy/**/*.ps1", "deploy/**/*.yaml", "deploy/**/*.yml",
                "scripts/*.sh", "scripts/*.ps1", "infrastructure/**/*.sh", "infrastructure/**/*.js",
                "infrastructure/**/*.yml", "frontend/web/nginx/*"):
    for f in ROOT.glob(pattern):
        t = f.read_text(encoding="utf-8", errors="ignore")
        readers |= set(re.findall(r"\$\{?([A-Z][A-Z0-9_]{2,})", t))
        readers |= set(re.findall(r"env_get\s+\"?([A-Z][A-Z0-9_]+)", t))
        readers |= set(re.findall(r"Get-EnvValue\s+'?([A-Z][A-Z0-9_]+)", t))
readers |= {"COMPOSE_PROFILES"}  # read by Docker Compose itself

print("Project: is .env the single source of every setting?")
missing = sorted((app_vars & example_vars) - compose_api_vars - WIRING - DEV_PROFILE_KEYS)
if missing:
    bad("In .env.example but not passed to the API by docker-compose.yml (Docker would ignore them): " + ", ".join(missing))
else:
    ok("every app setting in .env.example reaches the API under Docker; Kubernetes loads the whole .env")
undocumented = sorted(app_vars - example_vars - WIRING)
if undocumented:
    bad("App settings missing from .env.example: " + ", ".join(undocumented))
else:
    ok("every app setting is documented in .env.example")
dead = sorted(example_vars - readers)
if dead:
    warn("In .env.example but read by nothing: " + ", ".join(dead))
else:
    ok("every setting in .env.example is used")

env_path = ROOT / ".env"
if not env_path.exists():
    print("\nNo .env yet — create it with:  bash scripts/configure.sh   (Windows: .\\scripts\\configure.ps1)")
else:
    env = read_env(env_path)
    print(f"\nYour .env ({len(env)} settings):")
    unknown = sorted(k for k in env if k not in example_vars and k not in readers and not k.startswith("K8S_"))
    if unknown:
        warn("Not read by anything (typo?): " + ", ".join(unknown))
    else:
        ok("all names are known")
    booleans = {k for k in example_vars if re.search(rf"^#?\s*{k}=(true|false)\s*$", example_text, re.M)}
    for k in sorted(booleans):
        v = env.get(k, "")
        if v and v.lower() not in ("true", "false"):
            bad(f"{k}={v!r} — use true or false")
    needs = {
        "PAYMOB_ENABLED": ["PAYMOB_SECRET_KEY", "PAYMOB_PUBLIC_KEY", "PAYMOB_HMAC_SECRET", "PAYMOB_INTEGRATION_IDS"],
        "STRIPE_ENABLED": ["STRIPE_SECRET_KEY", "STRIPE_WEBHOOK_SECRET"],
        "WHATSAPP_ENABLED": ["WHATSAPP_PHONE_NUMBER_ID", "WHATSAPP_ACCESS_TOKEN"],
        "SMS_ENABLED": ["SMS_URL", "SMS_TOKEN"],
        "RECAPTCHA_ENABLED": ["RECAPTCHA_SITE_KEY", "RECAPTCHA_SECRET_KEY"],
        "AI_EXTERNAL_ENABLED": ["AI_EXTERNAL_API_KEY"],
        "AI_INTERNAL_ENABLED": ["AI_INTERNAL_MODEL"],
    }
    for switch, keys in needs.items():
        if env.get(switch, "").lower() == "true":
            empty = [k for k in keys if not env.get(k)]
            if empty:
                bad(f"{switch}=true but empty: {', '.join(empty)}")
            else:
                ok(f"{switch}: keys present")
    if env.get("APP_DOMAIN") and env.get("APP_DOMAIN", "").startswith("http"):
        bad("APP_DOMAIN must be the bare domain, without https://")
    if env.get("APP_DOMAIN") and not env.get("JWT_SECRET"):
        warn("APP_DOMAIN is set but JWT_SECRET is empty — run: bash scripts/configure.sh (fills the secrets)")
    hidden = [p for p in re.split(r"[,;\s]+", env.get("HIDDEN_PAGES", "")) if p]
    if hidden:
        known = set(re.findall(r"to: '/([^']*)'", (ROOT / "frontend/web/src/layouts/AppLayout.tsx").read_text(encoding="utf-8")))
        wrong = [p for p in hidden if p.strip("/").lower() not in known]
        if wrong:
            warn("HIDDEN_PAGES has names that aren't menu pages: " + ", ".join(wrong) + " (see the list in .env.example)")
        else:
            ok("HIDDEN_PAGES: " + ", ".join(hidden))

print()
if problems:
    print(f"{RED}{problems} problem(s){RESET}, {warnings} warning(s).")
    sys.exit(1)
print(f"{GREEN}Configuration OK{RESET}" + (f" ({warnings} warning(s))." if warnings else "."))

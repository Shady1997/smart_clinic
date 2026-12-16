# Integrations, single sign-on, images and platform tools (Phase 5)

Everything here is free and open source. Nothing on this page sends data anywhere unless a clinic sets it up.

## API keys and the integration API
**Settings → Integrations → New API key.** A key belongs to one clinic and has *scopes*:

| Scope | Allows |
|---|---|
| `patients.read` | search and read patients (names, contacts, record numbers) |
| `patients.write` | register patients from another system |
| `appointments.read` | appointment times and status (IDs only, no names) |
| `fhir.read` | the FHIR R4 API below (visits, diagnoses, results, medicines, vaccinations) |

The key is shown once and only its SHA-256 hash is stored. Optional: allowed IP addresses, expiry (default 365 days).
Each key may make 600 requests a minute (HTTP 429 above that). Every call is in the audit log with the key's id.

```bash
KEY=sck_...                                  # from Settings → Integrations
curl -H "Authorization: Bearer $KEY" https://<your-domain>/api/integration/v1/me
curl -H "X-Api-Key: $KEY" "https://<your-domain>/api/integration/v1/patients?q=01001234567"
curl -H "X-Api-Key: $KEY" "https://<your-domain>/api/integration/v1/appointments?from=2026-12-01T00:00:00Z&to=2026-12-08T00:00:00Z"
```
Staff sign-in tokens don't work on these addresses, and API keys don't work anywhere else.

## FHIR R4 (read-only)
Base address: `https://<your-domain>/fhir/r4` (JSON, `application/fhir+json`). `GET /fhir/r4/metadata` needs no key.

| Request | Returns |
|---|---|
| `GET /Patient/{id}` · `GET /Patient?identifier=MRN` · `GET /Patient?name=…` | Patient (MRN system `urn:smartclinic:clinic:{clinicId}:mrn`) |
| `GET /Encounter?patient={id}` | visits |
| `GET /Condition?patient={id}` | chronic conditions and visit diagnoses (ICD-10 when coded) |
| `GET /AllergyIntolerance?patient={id}` | allergies |
| `GET /Observation?patient={id}&category=laboratory` / `vital-signs` | lab values (text code) and vital signs (LOINC) |
| `GET /MedicationRequest?patient={id}` | prescribed medicines |
| `GET /Immunization?patient={id}` | vaccinations |
| `GET /Appointment?patient={id}` | appointments |
| `GET /Patient/{id}/$everything` | all of the above in one Bundle |

Errors come back as `OperationOutcome`. Lab tests are sent as text because clinics record them by name; map them to
LOINC on the receiving side if you need codes.

## Webhooks
**Settings → Integrations → New webhook**: a public `https` address and the events to send:
`appointment.booked`, `appointment.cancelled`, `appointment.completed`, `appointment.no_show`, `intake.submitted`,
`survey.low_score`, `lab.critical_result`. Addresses on private networks (localhost, 10.x, 192.168.x, cloud metadata…)
are refused, and redirects are not followed.

Body (IDs and codes only — fetch details with an API key):
```json
{"id":"evt_…","event":"appointment.booked","occurredAt":"2026-12-16T09:00:00Z","organizationId":"…","clinicId":"…",
 "data":{"patientId":"…","appointmentId":"…","doctorId":"…","date":"2026-12-20","time":"10:30"}}
```
Headers: `X-SmartClinic-Event`, `X-SmartClinic-Delivery` (same as `id`, use it to ignore repeats) and
`X-SmartClinic-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256 of "t.body" with your signing secret>`.

```python
import hmac, hashlib, time
def verify(secret: str, header: str, body: bytes) -> bool:
    parts = dict(p.split("=", 1) for p in header.split(","))
    if abs(time.time() - int(parts["t"])) > 300: return False
    expected = hmac.new(secret.encode(), parts["t"].encode() + b"." + body, hashlib.sha256).hexdigest()
    return hmac.compare_digest(expected, parts["v1"])
```
Failed deliveries are retried 5 times (10 s, 20 s, 40 s, 80 s). After 20 failed deliveries in a row the webhook is
switched off; fix the address and switch it on again. *Deliveries* shows the last 50 (kept 30 days).

## Single sign-on (OpenID Connect)
**Settings → Single sign-on** (organization owners/admins). Works with Keycloak, Microsoft Entra ID, Google Workspace,
Okta, Authentik — any OpenID Connect provider.

1. In the provider, create a *confidential* web client with the redirect address shown on the page
   (`https://<your-domain>/api/v1/auth/sso/callback`), scopes `openid email profile`. The provider must send a verified email.
2. Enter the issuer (exactly as the provider's discovery document says), client ID, client secret, and your email
   domains. *Check connection*, then switch single sign-on on.
3. Staff type their email on the sign-in page and get **Sign in with your organization**. Only people who are already
   members of the organization can sign in this way (invite them first).
4. Optional: *my provider asks for a second factor* (sign-ins count as two-step verified for organizations that
   require it) and *require single sign-on* (passwords stop working for staff; platform admins keep theirs).

The app uses the authorization-code flow with PKCE, a one-time state bound to the browser, and checks the ID token's
signature (provider keys), issuer, audience, expiry and nonce.

**Trying it with a local Keycloak (Docker):** add `127.0.0.1 keycloak` to your computer's hosts file
(Windows: `C:\Windows\System32\drivers\etc\hosts`), set `KEYCLOAK_ADMIN_PASSWORD` and `SSO_ALLOW_HTTP=true` in `.env`,
add `sso` to `COMPOSE_PROFILES` and start. Open http://keycloak:8081, create a realm (e.g. `clinic`), a client
(`smart-clinic`, client authentication on, redirect `http://localhost:3000/api/v1/auth/sso/callback` or your ngrok
address) and a user with a verified email that matches a staff account. Issuer: `http://keycloak:8081/realms/clinic`.
This Keycloak runs in development mode — for real use, use your organization's provider or a production Keycloak
(its own database and HTTPS, e.g. the Keycloak Operator on Kubernetes).

## Emergency access ("break-glass")
**Emergency access** in the menu: someone who normally can't see a patient's record (a receptionist, an organization
admin opening a clinic) enters the patient's record number and a reason (15+ characters) and gets **read-only**
access to that one patient for 5–240 minutes. Every page opened is in the audit log (`BREAK_GLASS_ACCESS`), the
organization's owners and admins are notified at once, and each use waits on the same page for a review by someone
else (appropriate / not appropriate, with a note). Limits: 3 open at a time per person; pages are reachable through
the patient's own tabs.

## DICOM images (Orthanc + OHIF)
Set `DICOM_ENABLED=true`; Docker: add `dicom` to `COMPOSE_PROFILES`; Kubernetes: `k8s.sh deploy` adds the `dicom`
component (Orthanc with a 50 GB volume in `smart-clinic-data`). `.dcm` files uploaded to a patient's documents are
virus-scanned as usual, then copied to Orthanc; the document shows **Open image viewer** (OHIF; Stone Web Viewer also
available). Orthanc has no sign-in of its own here and no published port: only the API and the web pods can reach it,
and nginx asks the API before **every** viewer request whether this browser holds a 30-minute pass for that one study
(set when a doctor with document access opens it; audited as `DICOM_VIEWED`). Requests that could list other studies
are refused. Orthanc is GPLv3 and runs as a separate, unmodified service.

## Clinic insights
**Clinic insights** (reports permission): appointments by weekday and hour, each doctor's booked share of working
hours, who may not come in the next 7 days (an explained estimate: the patient's past no-shows pulled towards the
clinic's rate, booking lead time, no-show-prone hours — send these an extra reminder), whether new patients come back
within 30/90/180 days, and chronic patients with no visit for 6 months to call back.

## Knowledge base
**Knowledge base**: how-tos and policies for staff, and questions-and-answers for patients. Patient articles appear as
*Questions & answers* on the clinic's website and the website assistant answers from them when its own rules don't
cover a question (never for medical questions — those still get the "talk to the doctor" answer).

## Help & support and feature flags
Clinics open tickets under **Help & support** (please no patient details); the platform team answers in
**Admin → Support tickets**. **Admin → Feature flags** switches features (clinic insights, FHIR/integrations, DICOM
viewer, knowledge base, support) on for everyone, a stable share of organizations, or named organizations.

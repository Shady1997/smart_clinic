# Smart Clinic SaaS

Multi-tenant, multi-specialty clinic platform for the MENA market — independent doctors and multi-clinic medical organizations on one platform.

This repository is the **foundation release**: blueprint milestones M1 (foundation) and M2 (identity, tenancy, RBAC), plus the core of M3 (patient registration and identity). Everything clinical (visits, documents, AI, prescriptions) is built on top of the tenant and permission model implemented here, which is why it comes first (blueprint section 20).

## What works today

| Area | Implemented |
|---|---|
| Identity | Registration (doctor, organization owner, patient), email verification, login with per-account lockout, rotating refresh tokens with reuse detection (httpOnly SameSite=Strict cookie), password reset, `/auth/me` |
| Two-step verification | TOTP (RFC 6238) with QR setup, replay protection, 10 single-use recovery codes, separate challenge token for the second sign-in step, per-organization "require two-step" policy enforced on every tenant request |
| Consent | Append-only consent records per patient and clinic (connection, AI, external AI, cross-clinic sharing, communications), recorded by staff in clinic or by the patient online, withdrawals kept as history, `ConsentService.hasActive()` for future AI routing |
| Patient connection | Self-registered patients issue a one-time 15-minute code; reception enters it to connect the patient's own profile to the clinic, with duplicate checks and rate limiting |
| Tenancy | Organization → clinics → memberships. Individual practices (1 clinic) and medical groups (many). One login across many clinics. Workspace switcher |
| Authorization | 35 permission codes bound to org or clinic scope, 7 system roles, custom clinic roles, anti-escalation rules, `@RequiresPermission` enforced server-side before every controller |
| Staff | Invitations by email with roles, accept flow, role changes, suspension, pending invitation management |
| Patients | Clinic registration, global identity + clinic-scoped demographics, per-clinic MRNs, Egyptian national ID parsing (DOB/sex, Arabic-Indic digits), AES-GCM encryption + HMAC lookup of national IDs, duplicate detection, Arabic-aware name search, POST-only ID lookup, patient self-registration |
| Medical records | Visits with chief complaint, symptoms (patient-reported vs clinician-observed), vital signs with plausibility limits and BMI, examination, assessment, ICD-10 diagnoses, plan and follow-up. Drafts belong to their doctor; finalized visits are locked and corrected only through amendments that keep full before/after copies and a reason |
| Medical history | Allergies (with reaction and severity, shown on every patient screen), chronic conditions, current medications, past surgeries, family, social and immunization history. Entries are resolved or marked "entered in error", never deleted |
| Examination orders | Doctors order lab, imaging, cardiology and pathology tests from a visit with priority and clinical indication; results recorded with abnormal flag; cancellation with reason; patient timeline combining visits, orders and results |
| Documents | Upload X-rays, lab reports, scans, clinical photos, DICOM and video to the patient file, a visit or an examination order. File type is detected from the file's bytes (renamed executables are rejected), 50 MB limit, SHA-256 checksum, private storage (local disk in dev, S3/MinIO otherwise), streamed only through the API with the user's token, every view/download audited, wrong uploads marked "entered in error" instead of deleted |
| Virus scanning | ClamAV scans every upload **before** it's stored. Infected files are rejected (HTTP 422) and nothing is saved; if the scanner is down, uploads are refused (fail closed). Every rejection is audited with the virus signature |
| Text extraction (OCR) | Background job reads PDFs with a text layer directly (PDFBox) and runs Tesseract OCR in Arabic + English on images and scanned PDFs (up to 20 pages). Text is shown in the viewer as machine-extracted, can be copied, and is retried or marked failed/unavailable honestly |
| Background jobs | Durable MongoDB job queue written in the same transaction as the business change (outbox), atomic claiming so several instances can run, exponential retries, dead-lettering, 30-day cleanup |
| Appointments | Doctor working hours per clinic (several blocks per day, Saturday-first week), slot length, time off, online-booking rules; free-slot calculation in the clinic's time zone; booking by staff or by connected patients from the portal; database-level guarantee against double-booking, including the same doctor across clinics and simultaneous requests; reschedule, cancel, check-in, no-show and **Start visit** from an appointment |
| Notifications | In-app bell with unread count for staff and patients; bilingual HTML/text emails rendered in each recipient's language and sent through the job queue with retries; per-user email preferences by category; appointment confirmations, changes and cancellations, a reminder the day before (skipped automatically if the appointment moves or is cancelled), new/cancelled online bookings for doctors, results for the ordering doctor, clinic connections for patients. Staff emails are deliberately generic — no patient names or clinical details |
| Payments | Provider abstraction with **Paymob** (Egypt), **Stripe** (international) and a built-in **sandbox**. Doctors can set a consultation fee and require online prepayment: the slot is held while the patient pays, confirmed only by a verified webhook (never by the browser redirect), released automatically if unpaid, and refunded automatically when the clinic cancels or the patient cancels in time. Signature-verified webhooks with replay protection, amount/currency checks, idempotency keys, late-payment handling, partial/full refunds by staff, patient receipts, integer minor units with per-currency precision |
| Urgent chat | Paid patient–doctor chat: doctors set price, availability, session length and reply promise; patients pay and the chat opens on the verified payment; live messages and photo/PDF attachments (virus-scanned, type-checked, visible only to the two participants); mute (messages still arrive, no sound/bell), close with a summary for the patient, block/unblock patients; automatic refund if the doctor never replies; country emergency number always on screen |
| Live updates | STOMP over WebSocket: token-authenticated connections, each user can only subscribe to their own queues, no sending over the socket (writes go through the API). Instant chat messages, notification bell and chime; polling fallback if the connection drops |
| Medications & prescriptions | Country drug catalogue searchable in Arabic and English (brand or generic) with alternatives; deterministic safety checks — allergies (ingredient and class cross-matching, Arabic allergy names), interactions with other items and current medicines, duplicate therapy — that never pass silently when data is missing; assistants draft, only doctors finalize; all dosing fields required; blocking alerts need a written reason that's stored with the prescription; finalized prescriptions are locked (cancel-and-replace); print view; patients see and print their prescriptions. Drug data is imported from licensed CSV sources; a small DEMO set is loaded in development and flagged on every screen |
| Specialty templates | Six built-in, bilingual templates (general practice, cardiology, dermatology, paediatrics, orthopaedics, neurology) add structured fields to visits: choices, multi-choice, numbers with units and ranges, 0–10 scales, yes/no, dates, text. Values are validated on the server against the exact template version, required fields block finalizing, and amendments track them. Organizations copy and customise templates in a visual editor with preview; published versions are immutable and every visit keeps its version, so history never changes |
| AI assistance | History summaries, examination ideas and medicine options for doctors. Hybrid routing: an in-house model first (OpenAI-compatible endpoint), an external provider (Anthropic Claude) only with organization permission and the patient's external-AI consent and always de-identified, and a clearly labelled rule-based demo for development. Every statement cites the patient's records; uncited items are flagged. Medicine options carry no doses and go through the deterministic allergy/interaction checks. Nothing enters the record unless a doctor accepts it (accepted exams become orders marked AI-suggested; medicines are added to the draft prescription without dosing). Each request records model, prompt version, routing, sources used and decisions |
| Follow-up chatbot | After a finalized visit the doctor starts a follow-up: patient instructions, check-in days and questions from a library (temperature, pain, breathing, blood sugar, blood pressure, wound, fluids…) each with a built-in red-flag rule. Patients answer short check-ins and ask questions in the portal; answers come only from the doctor's instructions and cite the instruction used — anything else goes to the doctor. Emergency words in Arabic or English (chest pain, «ضيق تنفس», «اغمي عليا»…) instantly show emergency instructions with the country's number and alert the doctor as urgent; feeling worse, forwarded questions and two missed check-ins also escalate. Doctors work from a follow-up board (reply, mark seen, resolve, end) |
| Subscriptions | Platform plans (Solo, Clinic, Medical group) with per-currency prices, limits (clinics, doctors, staff, monthly AI requests) and features; 14-day trial for every new organization; subscribe, renew, upgrade with a prorated credit, downgrade at the next renewal, don't-renew; paid through the same providers as other payments; reminders 7 days before the period ends, 7-day grace when overdue, then expiry. Expired organizations keep full read/export access and can finish work (finalize, reply to patients) — only new work is paused; patients are never affected. Invoices with VAT by country and a print view; status banner for the whole team |
| Platform administration | Super-admin portal at `/admin` for platform staff (listed in `PLATFORM_ADMIN_EMAILS`; two-step verification required outside development): overview (organizations, subscriptions, estimated MRR, collections, trials ending, overdue, AI usage, failed jobs, urgent follow-up alerts, rejected webhooks), organization search and detail with suspend/reactivate, trial extension and complimentary plans (reason required, audited), AI quality per task and routing, failed background jobs with retry/dismiss, drug-data datasets and CSV import, system health and configuration warnings. Never shows patient data |
| Production readiness | Startup safety check that refuses unsafe production settings, per-IP rate limits, HSTS and permissions headers, Prometheus metrics on an internal port with alert rules, JSON logs without patient data, least-privilege MongoDB role (audit and consents append-only), encrypted backup/restore scripts with a restore drill, k6 load test, CI security scans, Caddy TLS overlay. Patients and staff can download all their data and request account deletion (processed by admins; clinic records retained). Draft privacy policy, terms and consent wording in Arabic and English at `/privacy` and `/terms` |
| Audit | Append-only audit log of auth, membership, patient access and every denied tenant/permission check |
| Frontend | React + TypeScript + MUI, full Arabic RTL / English LTR, light/dark, persistent clinic context band, onboarding, patients, staff, activity log, patient profile |
| Quality | Tenant-isolation integration test (blueprint 5.3) as CI merge gate, national ID unit tests, translation parity tests, CI with secret scanning |

## Quick start

### Option A — everything in Docker (recommended)
Only **Docker** is required (Docker Desktop on Windows/macOS with ≥ 6 GB memory for Docker, or Docker Engine + Compose v2 on Linux).

```bash
docker compose up -d --build          # first build: 5–15 min (downloads Maven and npm packages)
docker compose ps                     # wait until "api" shows (healthy)
```
Open **http://localhost:3000**. Also available: API docs http://localhost:8080/api/v1/docs · emails http://localhost:8025.

The containers include everything: Java 21 runtime, Tesseract OCR with Arabic and English, fonts for PDF rendering, nginx serving the web app and proxying `/api` and `/ws`, MongoDB (replica set), Redis, ClamAV and Mailpit. Uploaded documents are kept on the `documents-data` Docker volume (production uses an encrypted S3 bucket). The API runs with the `dev` profile: payment sandbox, demo drug data (not for clinical use), the rule-based demo AI assistant, and `admin@smartclinic.local` as platform administrator.

ClamAV downloads virus signatures on its first start (5–10 minutes, ~2 GB RAM). Until it's ready, uploads are refused with "virus scanner unavailable"; everything else works.

Useful commands: `docker compose logs -f api` · `docker compose down` (stop) · `docker compose down -v` (stop and delete all data).

### Option B — apps on your machine (hot reload)
Requirements: Docker, JDK 21, Maven 3.9+, Node 22.
```bash
docker compose -f docker-compose.yml -f docker-compose.local-dev.yml up -d mongo mongo-init redis mailpit   # infrastructure with host ports
cd backend/smart-clinic-api && mvn spring-boot:run -Dspring-boot.run.profiles=dev     # API on :8080
cd frontend/web && npm install && npm run dev                                         # web on http://localhost:5173
```
IntelliJ: set *Active profiles* to `dev` in the `SmartClinicApplication` run configuration. Without the `dev` profile the app refuses to start (no secrets) — intentional. Optional locally: `docker compose -f docker-compose.yml -f docker-compose.local-dev.yml up -d clamav` plus `SCANNER_TYPE=clamav`, and `sudo apt install tesseract-ocr tesseract-ocr-ara` for OCR. In this mode emails are printed to the API log as `[DEV EMAIL] … link=…` unless you set `MAIL_TRANSPORT=smtp SMTP_HOST=localhost SMTP_PORT=1025 SMTP_AUTH=false SMTP_STARTTLS=false`.

If the build fails with `ExceptionInInitializerError ... TypeTag :: UNKNOWN`, the IDE is using an old Lombok: reload Maven so it uses the pinned 1.18.42.

### Running the tests
```bash
# With Docker only (no Java/Maven/Node needed):
docker compose -f docker-compose.test.yml run --rm backend-tests     # unit + integration tests (Testcontainers)
docker compose -f docker-compose.test.yml run --rm frontend-tests    # typecheck, unit tests, production build

# Or with local tools:
cd backend/smart-clinic-api && mvn verify
cd frontend/web && npm test
```

**Behind your own reverse proxy:** forward `/ws` with WebSocket upgrade headers (see `infrastructure/nginx/web.conf`).

### Try the core flow
1. Register as a doctor → set up your practice (country, first clinic).
2. Register a patient, with or without a national ID (try `29001010101234`).
3. Invite an assistant from **Staff**; copy the link from the API log; register with that email and accept.
4. Sign in as the assistant — they can register patients but the activity log is hidden and audit endpoints return 403.
5. Open **Security**, scan the QR code with an authenticator app, save the recovery codes. Then in **Settings**, require two-step verification for the organization.
6. Open a patient → **Visits → Start visit**. Fill in symptoms, vitals and a diagnosis, order a chest X-ray, then **Finalize**. Try editing afterwards: you'll need **Amend** with a reason, and the change appears in the amendment history. Add an allergy under **Medical history** and see it appear in red under the patient's name.
7. Open a patient → **Documents → Upload document** and drop in an image or PDF. On an examination order, use **Attach report / images**; the file appears on the order card and in the visit's attachments.
8. **Appointments → Working hours**: set your hours, then **Book appointment** for a patient, **Check in** and **Start visit**. Connected patients can book from their portal.
9. Upload a lab report PDF or a photo of a report; after a few seconds **Text ready** appears and the viewer shows the extracted text.
10. Book an appointment for a connected patient: the patient sees it under the bell and gets an email. In Docker, open **http://localhost:8025** (Mailpit) to read every email the app sends; in the dev profile the backend prints `[DEV EMAIL]` lines instead.
11. **Working hours → Consultation fee**: set e.g. 300 and switch on "Patients must pay online". Book as a connected patient from the portal: you're taken to the test checkout (sandbox) — pay or decline, and watch the appointment get confirmed or released. Refund it from **Payments**.
12. **Urgent chat → Chat settings**: offer chat with a price. In the patient portal press **Urgent chat**, pay on the sandbox page, and chat from both sides — messages appear instantly. Try mute, attach a photo, close with a summary, and block.
13. Add the allergy "Penicillin" (or «حساسية من البنسلين») to a patient, open a visit → **Prescriptions → New prescription**, add Augmentin and Brufen, **Save and check**: you'll see the allergy alert. **Approve and finalize** asks for a reason for each serious alert. Then **Print**.
14. Start a visit and pick **Cardiology** as the specialty template; fill in NYHA class and chest pain (required to finalize). Then **Specialty templates → Copy to customise**, change a field, **Publish**, and start another visit with your template.
15. **Settings → AI assistance for doctors**: switch on. On a patient, record the **AI processing** consent. In a visit, open **AI assistant** and try the three buttons; accept an examination (it becomes an order) or a medicine (it's added to the draft prescription without a dose). In development this uses the *demo assistant*, a rule engine, not a model.
16. Record the **communications** consent for a connected patient, finalize a visit and press **Start follow-up**. In the patient portal open the follow-up: answer a check-in (try temperature 39.8), ask "Can I shower?" (answered from the instructions if AI consent is recorded, otherwise sent to the doctor) and type «عندي ضيق في التنفس» to see the emergency path. Watch it all arrive on **Follow-ups**.
17. **Billing**: your organization starts on a 14-day trial. Pick a plan, check the VAT breakdown and pay on the sandbox; the invoice appears with a number and a print view. Try inviting more doctors than the trial allows.
18. **Admin portal**: in the dev profile `admin@smartclinic.local` is a platform administrator. Register that email, sign in and open **Admin** in the top bar (or go to `/admin`).
19. **Your data**: in the patient portal (or Security for staff) download your data as JSON or request account deletion; process the request in **Admin → Data requests**.
20. Register a patient account, fill in the profile, press **Show my code**; as the doctor, use **Connect with code** on the Patients page. Back in the patient account, switch on AI decision support for that clinic and see it appear in the clinic's consent history.

## Public demo address from your own PC (ngrok, free)

See [documentation/hosting-ngrok.md](documentation/hosting-ngrok.md):  `bash deploy/ngrok/tunnel.sh setup` then `bash deploy/ngrok/tunnel.sh up`.

## Free online demo (Oracle Cloud)

One free server, automatic HTTPS, demo data only: see [documentation/hosting-oracle-free.md](documentation/hosting-oracle-free.md).

```bash
bash deploy/oracle/prepare-server.sh && bash deploy/oracle/make-env.sh
docker compose -f docker-compose.yml -f docker-compose.cloud.yml up -d --build
```

## How tenant isolation works

Every tenant-scoped request carries `X-Organization-Id` and (for clinic data) `X-Clinic-Id`. These are a **selection, never proof**. `TenantContextInterceptor` resolves them against `organization_memberships` / `clinic_memberships` on every request, computes effective permissions, and rejects anything else with an audited 403. Patients are only reachable through a `patient_clinic_links` row for the active clinic; any other id returns 404 so identifiers cannot be probed. Access tokens contain no tenant or permission claims, so revoking a membership takes effect on the next request.

`DataRightsIT` covers the personal export (own data only) and deletion (request, admin processing, sign-in blocked, clinic record retained); `ProductionSafetyCheckTest` and `RateLimitFilterTest` cover the safety check and limited endpoints. `AdminIT` covers admin-only access, the absence of patient data in organization details, suspension (staff blocked, patients not) with required reasons, trial extension and complimentary plans, failed-job retry, and the AI-quality and system views. `SubscriptionIT` covers the trial, plans, VAT quote, subscribe and invoice, prorated upgrade, scheduled downgrade, past-due → expired, the expiry guard (writes paused, reads kept, renewal restores), seat limits, the AI quota and isolation; `ProrationTest` covers the money maths. `FollowUpIT` covers consent and account requirements, required answers, red flags from answers and from text, worsening, instruction-only answers vs forwarding (with and without AI consent), emergency words, doctor replies and resolution, ending, missed check-ins and isolation; `RedFlagDetectorTest` and `FollowUpRulesTest` cover the detector, thresholds, answer validation and instruction splitting. `AiIT` covers the organization switch and patient consent, cited summaries with model and prompt version, doctor-only acceptance, exam orders marked AI-suggested, rejections, medicine options flagged by the allergy check and added without doses, and isolation; `AiRouterTest`, `DeidentifierTest` and `OutputParserTest` cover routing rules, identifier removal and output validation. `SpecialtyTemplatesIT` covers the built-in templates, default template from the clinic's specialty, value validation, required fields on finalize, amendments, custom templates with versions, historical stability and isolation; `TemplateValidatorTest` covers the rules. `PrescriptionsIT` covers catalogue search (English, Arabic, generic), alternatives, assistant drafting vs doctor-only approval, mandatory acknowledgement of allergy and interaction alerts, interactions with current medicines, incomplete dosing, cancellation, portal visibility and isolation; `SafetyEngineTest` and `MedicationImporterTest` cover the rules and the CSV import. `ChatIT` covers paid activation, two-way messages and unread counts, mute (delivered but silent), close and summary, block → close + refund + no new requests, no-reply refund on expiry, attachments, and that other doctors/patients can't read a chat; `RealtimeAuthInterceptorTest` proves unauthenticated sockets and other users' channels are refused. `PaymentsIT` covers prepaid booking holds, forged webhooks, replayed and wrong-amount events, expiry, late payments (slot retaken or auto-refunded), cancellation refunds, partial staff refunds and access control; `StripeSignatureTest` and `PaymobHmacTest` check signature verification. `NotificationsIT` covers patient and doctor notifications, queued emails in the right language, the reminder schedule and its skip logic, email preferences, privacy of staff emails and that users can't touch others' notifications; `EmailServiceTest` checks rendering, RTL and HTML escaping. `AppointmentsIT` covers availability, off-grid and out-of-hours rejections, four simultaneous requests for one slot (exactly one wins), cancellation freeing the slot, check-in → start visit, cross-clinic double-booking, schedule permissions and patient-portal booking. `MalwareRejectionIT` proves infected files are rejected with nothing stored and that a scanner outage refuses uploads; `ClamAvScannerTest` checks the clamd protocol. `DocumentsIT` also checks background PDF text extraction. `DocumentsIT` covers content-based type detection, disguised executables, linking to the right patient's visits/orders, streaming headers, role permissions and cross-clinic isolation. `ClinicalRecordsIT` covers the visit lifecycle, version conflicts, implausible vitals, amendments, orders, history, assistant/doctor permissions, draft authorship and cross-clinic isolation. `MfaFlowIT` covers setup, wrong codes, replay, recovery codes, token-type confusion and the organization policy. `PatientConnectionIT` covers share codes and both sides of consent. `TenantIsolationIT` exercises guessed ids, forged headers, cross-org clinic ids, search, national-ID lookup and identity linking across two organizations. Keep it green; extend it with every new module.

## Before staging

- Provide `JWT_SECRET`, `FIELD_ENCRYPTION_KEY`, `IDENTITY_HMAC_KEY` from a secrets manager (the app refuses to start without them outside `dev`/`test`).
- Implement a production `EmailSender` (only the dev logging adapter exists; startup fails without one by design).
- Move field encryption to KMS envelope encryption with key ids.
- Restrict the MongoDB application role so it cannot update or delete `audit_logs` or `patient_consents`.
- Set `MAIL_TRANSPORT=smtp` with `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD` and `MAIL_FROM` for your provider (SES, SendGrid, Mailgun, Postmark…). Without a transport the app won't start, so emails can't be silently dropped.
- **Platform administrators:** set `PLATFORM_ADMIN_EMAILS` and keep `PLATFORM_ADMIN_REQUIRE_MFA=true`; each administrator must turn on two-step verification. Review the **System** page in the admin portal: amber values (demo drug data, no virus scanner, log-only email, payment sandbox) must be resolved before launch.
- **Plans and prices** in `backend/smart-clinic-api/src/main/resources/billing/plans.json` are placeholders, as are the VAT rates: set them commercially and confirm tax treatment (and e-invoicing obligations such as Egypt's ETA and Saudi ZATCA) with a tax adviser before charging customers.
- **AI:** configure an in-house model (`AI_INTERNAL_ENABLED`, `AI_INTERNAL_BASE_URL`, `AI_INTERNAL_MODEL`) and/or an external one (`AI_EXTERNAL_ENABLED`, `ANTHROPIC_API_KEY`); set `AI_DEMO_ENABLED=false`. Review the external provider's data-processing terms and the country's rules on cross-border health data before allowing external AI. See ADR-025.
- **Drug data (required before clinical use):** set `MEDICATIONS_SEED_DEMO=false` and import a licensed national product list and interaction database with `POST /api/v1/admin/medications/import` and `/admin/interactions/import` (platform admin; CSV format in `backend/smart-clinic-api/src/main/resources/medications/README.md`). Have a clinical pharmacist review the data and the safety rules (see ADR-023).
- Payments: set `PAYMENT_SANDBOX_ENABLED=false` and configure real providers — Paymob (`PAYMOB_ENABLED`, `PAYMOB_SECRET_KEY`, `PAYMOB_PUBLIC_KEY`, `PAYMOB_HMAC_SECRET`, `PAYMOB_INTEGRATION_IDS`) and/or Stripe (`STRIPE_ENABLED`, `STRIPE_SECRET_KEY`, `STRIPE_WEBHOOK_SECRET`). Register the webhook URLs `https://<your-domain>/api/v1/payments/webhooks/paymob` and `/stripe` in each dashboard, and run a full sandbox test with each provider before going live (see ADR-021).
- Use `STORAGE_TYPE=s3` with a bucket that enforces encryption (SSE-KMS) and blocks public access; the local-disk store is for development only.
- Run with `SCANNER_TYPE=clamav` (the Docker setup does this). The dev default `none` marks files `NOT_SCANNED` and shows a warning.
- Replace the placeholder consent wording version (`ConsentService.DEFAULT_POLICY_VERSION`) with legally reviewed text per country.

## Verification status of this drop

- **Frontend:** type-checked, production-built, and 25 unit/component tests pass (money and dates, legal pages, specialty forms, safety alerts, AI citations, follow-up conversation, error messages, and checks that every translation key, backend error code and safety alert has English and Arabic text).
- **Backend unit tests:** the 21 pure-logic test classes (67 tests: safety engine, red-flag detector, de-identification, AI routing and prompts, slot generation incl. daylight saving, proration/VAT, expiry policy, Stripe signatures, CSV import, encryption, TOTP, national IDs, file types, ClamAV protocol, templates, production safety check) were compiled and executed against the real source and pass.
- **Backend as a whole:** compiled against generated Lombok accessors to catch every error involving the project's own types (7 real compile errors found and fixed). Code that calls Spring/Jackson/MongoDB APIs and the 18 integration test classes need the real libraries: run `mvn verify` (or the Docker test runner above) and fix anything it reports.

## Repository layout

```
backend/smart-clinic-api     Spring Boot modular monolith (identity, tenancy, authorization, audit, patients)
frontend/web                 React app (staff portal + patient profile; super-admin comes later)
infrastructure/              nginx, MongoDB replica-set init
documentation/               ADRs, architecture notes, backlog status
.github/workflows/ci.yml     secrets scan, backend verify, frontend typecheck/test/build
```

See `documentation/backlog-status.md` for exactly which SC-xxx stories are done, partial or next.

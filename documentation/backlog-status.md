# Backlog status (SC-001 – SC-173)

✅ done · 🟡 partial · ⬜ not started

## Epic 01 – Foundation
✅ SC-001 Spring Boot · ✅ SC-002 React TS · ✅ SC-003 MongoDB (replica set, transactions, auditing) · ✅ SC-004 Redis (login lockout) · ➖ SC-005 RabbitMQ (not needed: jobs use a durable MongoDB queue, ADR-018; the unused container was removed) · ✅ SC-006 Docker · ✅ SC-007 CI · ✅ SC-008 OpenAPI · ✅ SC-009 Global errors · ✅ SC-010 Request tracing

## Epic 02 – Identity
✅ SC-011 Doctor registration · ✅ SC-012 Org owner registration · ✅ SC-013 Login/logout · ✅ SC-014 Email verification · ✅ SC-015 Password recovery · ✅ SC-016 MFA (TOTP, recovery codes, org policy) · ✅ SC-017 Sessions (rotation + reuse detection) · 🟡 SC-018 Profile (read only) · 🟡 SC-019 Suspension (enforced at login/refresh; no admin UI) · ✅ SC-020 Login audit

## Epic 03 – Multi-tenancy
✅ SC-021 – SC-029 · 🟡 SC-030 Org settings (name, language, require two-step, patient-connected profiles; remaining flags next)

## Epic 04 – RBAC & assistants
✅ SC-031 – SC-037 · 🟡 SC-038 Assistant audit history (events recorded; per-user filter UI next)

## Epic 05 – Patients
✅ SC-039 Clinic registration · ✅ SC-040 Self-registration (profile + share-code clinic connection) · ✅ SC-041 ID validation · ✅ SC-042 Egyptian DOB extraction · 🟡 SC-043 Other countries (generic parser; SA/AE parsers needed) · ✅ SC-044 Search by ID (POST lookup) · ✅ SC-045 Search by phone/name · ✅ SC-046 Duplicate detection · ✅ SC-047 Link to clinic (staff registration and patient share code) · ✅ SC-048 Consent (staff and patient sides, append-only history) · 🟡 SC-049 Edit (API done, UI next) · ✅ SC-050 Profile

## Epic 06 – Medical records
✅ SC-051 Create visit · ✅ SC-052 Symptoms · ✅ SC-053 Vital signs · ✅ SC-054 Examination · ✅ SC-055 Doctor assessment · ✅ SC-056 Diagnosis (ICD-10 format check; terminology lookup later) · ✅ SC-057 Timeline · 🟡 SC-058 Previous medications (as history entries; prescriptions in Epic 10) · 🟡 SC-059 Treatment outcome (via follow-up visits; structured outcome later) · ✅ SC-060 Complete (finalize) visit · ✅ SC-061 Amend completed visit
➕ Examination orders (lab/imaging/cardiology/pathology) with results and cancellation — pulled forward from the doctor's request

## Epic 07 – Medical documents
✅ SC-062 Upload image · ✅ SC-063 Upload PDF · ✅ SC-064 Upload video · 🟡 SC-065 DICOM (upload, storage and download; in-browser DICOM viewer later) · ✅ SC-066 Preview (images, PDF, video) · ✅ SC-067 Secure downloads + ClamAV scanning before storage, infected files rejected, fail-closed · ✅ SC-068 OCR extraction (PDF text layer + Tesseract Arabic/English, background job) · ✅ SC-069 Processing status · ✅ SC-070 Document permissions

## Epic 11 – Appointments
✅ SC-108 Doctor schedule · 🟡 SC-109 Clinic working hours (per doctor; clinic-level opening hours later) · ✅ SC-110 Availability · ✅ SC-111 Book (staff + patient portal) · ✅ SC-112 No double booking (DB-enforced, cross-clinic, concurrent) · ✅ SC-113 Reschedule · ✅ SC-114 Cancel · ⬜ SC-115 Waiting list · ✅ SC-116 Reminders (24 h before, configurable) · ✅ SC-117 Check-in (+ start visit)

## Epic 14 – Notifications
✅ SC-136 In-app notifications · ✅ SC-137 Email notifications (SMTP, bilingual templates) · ✅ SC-138 Preferences · ✅ SC-139 Appointment reminders · 🟡 SC-140 Chat notifications (with Epic 12) · 🟡 SC-141 AI completion notifications (with Epic 09) · ✅ SC-142 Retry failed email (job queue, then FAILED) · ✅ SC-143 Templates (message bundles; editable templates in the super-admin later)

## Epic 15 – Billing and payments
✅ SC-144 Subscription plans · ✅ SC-145 Subscribe organization (14-day trial) · ✅ SC-146 Billing cycle (monthly/yearly, prorated upgrades, downgrades at renewal) · ✅ SC-147 Local gateway (Paymob) · ✅ SC-148 International gateway (Stripe) · ✅ SC-149 Multiple currencies (minor units, per-currency precision, country → provider) ·  ✅ SC-150 Renewal (reminder, grace period, expiry with read access kept) · ✅ SC-151 Refunds (manual, automatic on cancellation/late payment) · ✅ SC-152 AI usage quotas (monthly, per plan) · 🟡 SC-153 Invoices (numbered, VAT by country, printable; official e-invoicing — Egypt ETA, KSA ZATCA — not integrated) · 🟡 SC-154 Reconciliation (server-side status checks on return and at expiry; daily report later)
➕ Online consultation-fee prepayment for portal bookings · ⬜ Fawry (cash reference codes) adapter

## Epic 12 – Paid urgent chat
✅ SC-118 Chat pricing · ✅ SC-119 Payment request · ✅ SC-120 Activate on verified payment · ✅ SC-121 Real-time messages (WebSocket) · ✅ SC-122 Attachments (photo/PDF, scanned) · ✅ SC-123 Mute · ✅ SC-124 Unmute · ✅ SC-125 Block · ✅ SC-126 Close (with summary) · ✅ SC-127 History · ✅ SC-128 Refund (automatic if unanswered, manual from Payments)
✅ SC-140 Chat notifications (Epic 14)

## Epic 08 – Specialty templates
✅ SC-071 Specialties (from templates; clinic main specialty) · ✅ SC-072 Specialty templates (6 built-in, bilingual) · ✅ SC-073 Fields in visits · ✅ SC-074 Configure forms (organization templates, editor, preview) · 🟡 SC-075 AI specialty context (guidance stored per template; used by Epic 09) · ✅ SC-076 Template versioning (immutable published versions, visits pinned to their version)

## Epic 09 – AI clinical intelligence
✅ SC-077 History summary · ✅ SC-078 Cited sources · ✅ SC-079 Examination suggestions · ✅ SC-080 Accept suggestion (creates order, marked AI-suggested) · ✅ SC-081 Reject with reason · 🟡 SC-082 Document analysis (extracted text is used as cited context; image/DICOM analysis not included) · ✅ SC-083 Hybrid routing (internal → external with consent + de-identification → demo) · ✅ SC-084 AI audit (model, prompt version, routing, sources, decisions) · ⬜ SC-085 Quality monitoring dashboard (data is recorded; dashboard in Epic 16)
✅ SC-100 Suggest medicine options (no doses; deterministic safety checks) · ✅ SC-101 Reject AI medicine suggestion

## Epic 13 – Follow-up chatbot
✅ Doctor starts a follow-up from a finalized visit (instructions, schedule, questions) · ✅ Scheduled check-ins with reminders · ✅ Structured answers with red-flag rules · ✅ Emergency-word detection (Arabic, Egyptian Arabic, English), always on · ✅ Questions answered only from the doctor's instructions, with citations; otherwise forwarded · ✅ Escalation to the doctor (urgent/routine) with notifications · ✅ Missed check-in detection · ✅ Doctor board: reply, mark seen, resolve, end · ✅ Outcome summary · ⬜ SMS/WhatsApp delivery for patients without the portal

## Epic 10 – Medication and prescriptions
✅ SC-095 Medication catalogue (per country, CSV import, versioned datasets) · ✅ SC-096 Search (English/Arabic, brand/generic) · ✅ SC-097 Drug information · ✅ SC-098 Allergy checks · ✅ SC-099 Interaction checks ·  ✅ SC-102 Alternatives · ✅ SC-103 Draft · ✅ SC-104 Edit · ✅ SC-105 Doctor finalizes (with acknowledgements) · ✅ SC-106 History (patient tab + portal) · ⬜ SC-107 Pharmacy availability (needs a pharmacy integration)
⬜ Dose-range checking (needs licensed dosing data) · ⬜ Electronic prescription transmission (country-specific)

## Epic 16 – Super-admin portal
✅ Platform overview (organizations, subscriptions, revenue estimate, collections, trials ending, overdue, AI usage, failed jobs, urgent alerts, rejected webhooks) · ✅ Organizations: search, detail, suspend/reactivate, extend trial, complimentary plan (reason required, audited) · ✅ SC-085 AI quality monitoring (failure, acceptance, unsupported and unknown-citation rates, latency, per task and routing; follow-up bot answered vs forwarded) · ✅ Background jobs: counts, failed jobs, retry/dismiss · ✅ Drug data: datasets and CSV import · ✅ System health and configuration warnings · ✅ Admin action log · ⬜ Plan editing in the UI (plans are configuration files) · ⬜ Support impersonation (deliberately not built: would need patient-data safeguards)

## Epic 17 – Production readiness
✅ Production safety check · ✅ Per-IP rate limiting · ✅ Security headers (HSTS, permissions policy) · ✅ Least-privilege MongoDB role (append-only audit and consents) · ✅ Prometheus metrics, alert rules, Grafana provisioning · ✅ JSON logging · ✅ Encrypted backup/restore scripts and drill procedure · ✅ k6 load test · ✅ CI security scans (Trivy, npm audit) · ✅ Caddy TLS production overlay · ✅ Personal data export and account deletion requests · ✅ Draft privacy policy, terms, consent wording (AR/EN) · ✅ Deployment guide, operations runbook, security overview
⬜ External penetration test · ⬜ Legal review of texts · ⬜ Field-encryption key rotation job · ✅ Kubernetes (K3s + Kustomize, deploy/k8s — Phase 1) · ⬜ SMS/WhatsApp channel

## Platform
✅ Background jobs: transactional outbox + durable MongoDB queue with retries and dead-lettering (RabbitMQ transport optional later, see ADR-018)

## Next, in order (blueprint section 18)
All epics in the blueprint have a first implementation. Before launch, work through the go-live checklist in documentation/deployment.md (legal review, licensed drug data, clinical validation, penetration test, provider sandboxes). Candidate next items: SMS/WhatsApp delivery, Fawry, e-invoicing (ETA/ZATCA), DICOM viewer, waiting list. Kubernetes: Phase 1 done (deploy/k8s/README.md).
3. RabbitMQ transport for jobs when workers are split out + RabbitMQ consumers (SC-005, Epic 14 foundation).
4. SC-049 patient edit UI, SC-043 Saudi/UAE ID parsers.
5. Epic 08 Specialty templates, then Epic 09 AI only after the above are proven.



# ADR-028: Platform administration without patient-data access

## Access
- Platform administrators are users flagged `platformAdmin` or listed in `PLATFORM_ADMIN_EMAILS` (the flag is then stored). `AdminGuard` protects every `/api/v1/admin/**` endpoint and the drug-data import; outside development the session must have passed two-step verification (`PLATFORM_ADMIN_REQUIRE_MFA=true`).
- Revoking an administrator: remove the email from the list **and** clear the database flag.

## No patient data
The portal works with counts, account metadata, subscriptions, invoices, job metadata and aggregate AI metrics. It never returns patient names, clinical content, messages or documents, and offers no "log in as" feature. AI failure lists show the error class only (not messages that could contain context). Any future support tooling that needs record access must go through the clinic (consented, audited, time-limited) rather than platform privileges.

## Actions
Suspend/reactivate an organization, extend a trial (1–90 days), grant a complimentary plan (until a date, max two years; excluded from revenue), retry or dismiss failed background jobs. Every action requires a reason (≥ 5 characters) and is audited as `ADMIN_*` with the actor; the organization page shows its admin history.

## Suspension
Suspended organizations' staff receive `ORGANIZATION_SUSPENDED` on every workspace request; data is retained; patients keep full access to their own portal (their records, appointments, prescriptions, chats and follow-ups remain readable through patient endpoints). Reactivation restores access immediately.

## Monitoring
AI quality: request volume, failure rate, acceptance (accepted ÷ reviewed items), unsupported items (no valid citation), requests with unknown citations, average latency — per task and routing, over 7/30/90 days — plus follow-up questions answered from instructions vs forwarded. These are the signals to watch after changing a model or prompt version. The aggregation currently runs in the application; move it to a MongoDB aggregation or a reporting store as volume grows.

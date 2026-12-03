# Security overview

| Area | Controls |
|---|---|
| Identity | Argon2/BCrypt password hashes, account lockout, per-IP rate limits on public endpoints, two-step verification (TOTP + recovery codes) with organization policy and mandatory for platform admins, short-lived access tokens (15 min) + rotating refresh tokens with reuse detection in an httpOnly SameSite=Strict cookie |
| Authorization | Organization → clinic tenancy enforced on every request, 37 permissions, system and custom roles with anti-escalation, doctor-only clinical approvals, separate patient-portal authority (own records + active clinic connection + consents) |
| Data protection | TLS everywhere, national IDs encrypted (AES-GCM) with HMAC lookup, documents in a private encrypted bucket streamed with `nosniff`/`no-store`, virus scanning before storage, no card data stored |
| Integrity | Append-only audit trail and consent history (database role denies update/delete), finalized visits and prescriptions immutable with amendment history, verified payment webhooks with replay protection |
| AI | Consent-gated, de-identified for external providers, citations validated, outputs never written to records without a doctor, deterministic medication safety checks |
| Platform staff | Admin portal without patient data, reasons required and audited for every action, no impersonation |
| Application | CSP and security headers (HSTS, frame-ancestors none, no-referrer, permissions policy), CORS allow-list, input validation, strict file-type detection, production safety check at startup |
| Supply chain | CI: gitleaks, Trivy filesystem and image scans, npm audit; pinned dependency versions |
| Monitoring | Alerts for errors, stuck jobs, webhook signature failures, sign-in attacks, unseen urgent patient alerts |

Penetration-test scope suggestion: tenant isolation (organization/clinic headers), patient-portal access to other patients' data, role escalation via custom roles, file upload (type confusion, malware), payment webhooks (forgery, replay, amount tampering), WebSocket subscriptions, AI prompt injection through documents, rate limits and lockouts.

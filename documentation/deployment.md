> **Free demo hosting:** to put a demo on one free Oracle Cloud server with HTTPS, follow [hosting-oracle-free.md](hosting-oracle-free.md).

# Deployment guide

## 1. Architecture in production
```
Internet ──HTTPS──▶ Caddy (TLS, HSTS) ──▶ web (nginx, static app, CSP)
                                      └──▶ api :8080 (Spring Boot, prod profile) ──▶ MongoDB replica set (rs0)
                                                       │  internal :8081 metrics ◀── Prometheus ──▶ alerts
                                                       ├──▶ Redis (rate limits, lockouts)
                                                       ├──▶ ClamAV (virus scanning)
                                                       ├──▶ S3-compatible bucket (documents, SSE-KMS)
                                                       ├──▶ SMTP provider · Paymob / Stripe · AI provider(s)
```
Docker Compose works for a single host (`docker compose -f docker-compose.yml -f docker-compose.prod.yml --profile monitoring up -d`, Docker Compose **2.24+**). For high availability use a managed MongoDB replica set (or Atlas), managed Redis, managed object storage and 2+ API instances behind a load balancer (WebSocket sticky sessions or a STOMP broker relay — see ADR-022; the job worker is safe to run on every instance).

## 2. Configuration (environment variables)
Inject secrets from a secrets manager (AWS Secrets Manager, GCP Secret Manager, Vault, Doppler…), never from files in the repository.

| Area | Variables |
|---|---|
| Core | `SPRING_PROFILES_ACTIVE=prod`, `WEB_BASE_URL=https://app.example.com`, `ALLOWED_ORIGINS=https://app.example.com`, `MANAGEMENT_PORT=8081`, `APP_DOMAIN` (Caddy) |
| Secrets | `JWT_SECRET` (≥ 48 random chars), `FIELD_ENCRYPTION_KEY`, `IDENTITY_HMAC_KEY` (from KMS), `MONGODB_URI` (least-privilege user, §4), `REDIS_URL` |
| Files | `STORAGE_TYPE=s3`, `S3_ENDPOINT`, `S3_REGION`, `S3_BUCKET`, `S3_ACCESS_KEY`, `S3_SECRET_KEY`; bucket private, versioned, SSE-KMS |
| Scanning / OCR | `SCANNER_TYPE=clamav`, `CLAMAV_HOST`; Tesseract is in the API image |
| Email | `MAIL_TRANSPORT=smtp`, `SMTP_HOST`, `SMTP_PORT`, `SMTP_USERNAME`, `SMTP_PASSWORD`, `MAIL_FROM` (SPF, DKIM and DMARC set up for the domain) |
| Payments | `PAYMENT_SANDBOX_ENABLED=false`; Paymob `PAYMOB_*`; Stripe `STRIPE_*`; webhook URLs registered at the providers |
| AI | `AI_DEMO_ENABLED=false`; in-house `AI_INTERNAL_*` and/or external `AI_EXTERNAL_ENABLED`, `ANTHROPIC_API_KEY` |
| Drug data | `MEDICATIONS_SEED_DEMO=false`, then import licensed data in the admin portal |
| Admins | `PLATFORM_ADMIN_EMAILS`, `PLATFORM_ADMIN_REQUIRE_MFA=true` |
| Limits | `RATE_LIMIT_AUTH_PER_MINUTE` (default 30), `RATE_LIMIT_WEBHOOK_PER_MINUTE` (300), `TRUST_FORWARDED_FOR=true` only behind the proxy |

The **production safety check** refuses to start while development settings remain and prints each variable to fix. `ALLOW_UNSAFE_PRODUCTION_CONFIG=true` exists for staging only.

## 3. First deployment
1. Provision MongoDB (replica set), Redis, bucket, SMTP, domain and DNS.
2. Create the least-privilege database user (§4) and a separate `backup` user.
3. Set the environment, start the stack, check `https://<domain>/actuator/health` returns `UP` (only `/actuator/health` is public; metrics stay on `:8081`).
4. Register the first platform administrator (email in `PLATFORM_ADMIN_EMAILS`), turn on two-step verification, sign in again, open **Admin → System**: no amber values should remain.
5. Import licensed drug data (**Admin → Drug data**) for each launch country.
6. Run a restore drill (operations.md §3) and a load test on staging (`scripts/load/smoke.js`).

## 4. Database hardening
`infrastructure/mongo/create-app-user.js` creates the `smartclinic` user with a custom role: read/write on application collections, **insert and read only** on `audit_logs` and `patient_consents` — the application can't alter or delete audit trails or consent history even if compromised. Enable MongoDB authentication, TLS, encryption at rest and network isolation (no public port).

## 5. Go-live checklist
Technical
- [ ] Production safety check passes (no `ALLOW_UNSAFE_PRODUCTION_CONFIG`)
- [ ] HTTPS with HSTS; web CSP in place (`infrastructure/nginx/web.conf`); metrics port not reachable from the internet
- [ ] Least-privilege DB user; MongoDB auth, TLS, encryption at rest; Redis password/TLS
- [ ] Bucket private, versioned, SSE-KMS, replicated; ClamAV signatures updating
- [ ] Encrypted daily backups running, restore drill done and timed (RTO/RPO recorded)
- [ ] Prometheus alerts routed to on-call (pages) and team channel (tickets); log shipping configured
- [ ] CI security scans green (Trivy, npm audit, gitleaks); dependencies up to date
- [ ] External penetration test completed and findings fixed
- [ ] Load test on staging meets thresholds at expected peak × 2

Clinical safety (see ADR-023, 024, 025, 026)
- [ ] Licensed drug and interaction data imported per country; pharmacist reviewed allergy aliases and rules
- [ ] Specialty templates reviewed by specialists
- [ ] AI tasks clinically validated in Arabic and English; prompt versions frozen; external-AI DPA signed if used
- [ ] Follow-up emergency phrases and thresholds reviewed by the clinical lead; escalation response expectations agreed with clinics; emergency numbers per country verified

Legal and commercial (see documentation/legal, ADR-027)
- [ ] Privacy policy, terms and consent wording reviewed by a lawyer per country; version bumped from `draft-2026-11`
- [ ] Registration with the data-protection authority where required (e.g. Egypt PDPC licence, KSA SDAIA); DPO appointed; data processing agreements with clinics
- [ ] Cross-border transfer assessment for every provider outside the country (cloud region, email, AI)
- [ ] Plans, prices and VAT confirmed; e-invoicing obligations (ETA/ZATCA) assessed
- [ ] Payment provider merchant accounts live; full sandbox tests passed including refunds and webhook retries
- [ ] Support process, incident response contacts and breach-notification procedure (72 h where required) in place

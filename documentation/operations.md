# Operations runbook

## 1. Monitoring
- **Metrics**: `GET :8081/actuator/prometheus` (internal). JVM, HTTP, MongoDB pool metrics plus Smart Clinic gauges: `smartclinic_jobs_dead`, `smartclinic_jobs_overdue`, `smartclinic_followup_urgent_open`, `smartclinic_followup_urgent_unseen_15m`, `smartclinic_subscriptions_past_due`, `smartclinic_webhooks_rejected_1h`, `smartclinic_login_failures_15m`, `smartclinic_ai_failed_1h`. No metric contains patient data.
- **Alerts**: `infrastructure/monitoring/alerts.yml`. Severity `page` → on-call phone; `ticket` → team channel.
- **Admin portal**: Overview, Background jobs, AI quality and System pages give the same picture in the app.

## 2. Alert playbook
| Alert | First steps |
|---|---|
| ApiDown / HighServerErrorRate | Check container/instance health and logs; `/actuator/health` on each instance; MongoDB primary and Redis reachable? Roll back the last deploy if it started after it. |
| UrgentFollowUpAlertUnseen | A patient reported emergency signs and no doctor has seen the alert for 15 minutes. Call the clinic using the contact on the organization page. Never contact the patient with clinical advice from the platform team. |
| BackgroundJobsStuck | Workers not running or blocked: check API logs for `JobWorker`, MongoDB load, recent deploys. Reminders, emails, OCR and payment expiries depend on it. |
| BackgroundJobsFailing | Admin → Background jobs: look at the error class; fix the cause (SMTP credentials, provider down), then Retry. |
| PaymentWebhookSignatureFailures | Wrong webhook secret after rotation, or someone probing. Compare provider dashboard deliveries; rotate secrets if leaked. |
| SignInAttackSuspected | Check source IPs in proxy logs; rate limits and account lockouts are active; block at the proxy/WAF if concentrated. |
| AiFailuresHigh | Provider outage or quota: check provider status; AI features degrade safely (doctors see "AI isn't available"). |

## 3. Backups and restore
- `infrastructure/backup/backup.sh`: daily `mongodump --oplog` (point-in-time consistent), gzip, encrypted with `age` to an offline-held key, uploaded to a separate backup account/bucket, checksum stored, 35-day retention. Documents: bucket versioning + cross-region replication.
- **Restore drill (quarterly)**: restore the latest backup into an isolated database with `infrastructure/backup/restore.sh`, start an API against it on a private network, sign in with a test account, open a few records, time the whole process. Record the date, duration (RTO) and backup age (RPO) in the operations log.
- Keys: the `age` private key and KMS key access are held by two named people; test access during each drill.

## 4. Logging
Production logs are JSON lines with the request id (`X-Request-Id`), ready for Loki/ELK/CloudWatch. The application logs identifiers and outcomes, never clinical content, message text, national IDs or tokens. Do not add request/response body logging. Retain application logs 30–90 days; the audit trail in MongoDB is the long-term record of access.

## 5. Routine tasks
- Weekly: Admin → System (no amber), Background jobs (no unexplained failures), AI quality (acceptance and unsupported rates stable).
- Monthly: dependency updates (CI scans), review platform admin list, review data requests (answer within 30 days).
- On key rotation: JWT secret (forces re-login), webhook secrets (update provider dashboards first), SMTP and provider keys. Field-encryption key rotation needs a re-encryption job (not yet automated — plan before the first rotation).

## 6. Incident response
1. Contain (revoke keys, block traffic, suspend the affected organization from the admin portal if needed).
2. Preserve evidence (logs, audit trail export).
3. Assess whether personal data was affected; involve the DPO.
4. Notify the regulator and affected clinics/patients within the legal deadline (often 72 hours) when required.
5. Fix, write a post-mortem, update this runbook.

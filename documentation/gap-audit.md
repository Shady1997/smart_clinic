# Smart Clinic — gap audit (December 2026)

Checked against the code, not assumed. **Done** = working end to end (backend + screen + tests). **Partial** = exists but
missing an important piece. **Missing** = not in the app. "Added in this update" = built in the December 13 update (dashboard, calendar, search, Patient 360, prescription sets, AI scribe, lab values, stock, insurance).

## 1. Clinical workflow (P0)
| Feature | Status | Evidence | Missing work |
|---|---|---|---|
| Patient registration & demographics | Done | `PatientController`, `RegisterPatientDialog`, duplicate check, national-ID parsing | — |
| Appointment scheduling | Partial | `AppointmentController`, `SchedulePage`, `SlotPicker` | Week/day calendar view → **added in this update** |
| Check-in & waiting queue | Partial | `/appointments/{id}/check-in`, statuses on `AppointmentsPage` | Waiting list with wait time on the dashboard → **added in this update** |
| Consultation workspace | Done | `VisitEditorPage`, specialty templates, AI panel | Voice scribe → **added in this update** |
| Clinical notes & diagnosis | Partial | `VisitContent`, `Diagnosis` (free ICD-10 code) | ICD-10 search list → **added in this update** |
| Vital signs & examination | Done | `VitalSigns` | — |
| Prescriptions | Done | `PrescriptionController`, `SafetyEngine` (allergy/interaction/duplicate), print | Saved medication sets → **added in this update** |
| Follow-up | Done | `FollowUpController`, check-ins, escalations | — |
| Medical history timeline | Partial | `TimelineService` | One Patient-360 view with filters → **added in this update** |
| Visit status | Done | draft → finalized → amendments | — |

## 2. Security & privacy (P0)
| Feature | Status | Evidence | Missing work |
|---|---|---|---|
| Role-based access | Done | custom roles, `@RequiresPermission`, `RoleController` | — |
| Tenant isolation | Done | `TenantGuard`, isolation integration tests | — |
| Audit trail | Done | `AuditController`, audit on record access/changes | — |
| MFA & secure login | Done | TOTP MFA, recovery codes, reCAPTCHA, IP blocking | — |
| Encryption | Partial | field encryption for sensitive data, https via ngrok | Encrypted document storage (S3 + KMS) in production |
| Sessions | Done | refresh tokens, logout | — |
| Backups | Partial | daily `mongodump` | Scheduled restore test |
| Consent & privacy | Done | consents, data export, deletion requests | Legal review for Egypt PDPL before launch |

## 3. Medical records (P0)
| Feature | Status | Evidence | Missing work |
|---|---|---|---|
| Structured history, allergies, chronic | Done | `HistoryController`, `AllergyBanner` | — |
| Previous prescriptions | Done | `/patients/{id}/prescriptions` | — |
| Lab results | Partial | `ExamOrder` (order + text result + abnormal flag) | Structured values with reference ranges → **added in this update** |
| Imaging & documents | Done | `DocumentController`, OCR, ClamAV scan | DICOM viewer (later) |
| Record versioning | Done | visit amendments | — |
| Identity verification | Partial | national-ID lookup | Photo/ID document check (later) |

## 4. Premium experience
| Feature | Status | Missing work |
|---|---|---|
| Dashboard (today, waiting, revenue, charts) | Missing (shortcuts only) | **Added in this update** |
| Calendar views | Missing | **Added in this update** |
| Patient search from anywhere | Missing | Top-bar search → **added in this update** |
| Patient 360 | Partial | **Added in this update** |
| Prescription sets | Missing | **Added in this update** |

## 5. Business modules
| Module | Status | Missing work |
|---|---|---|
| Billing | Partial | Cash desk, receipts, online payments, refunds exist; patient invoices with outstanding balance → later |
| Insurance | Missing | Companies, coverage, claims → **added in this update** |
| Pharmacy / inventory | Missing | Items, stock, expiry → **added in this update** |
| Laboratory | Partial | **Added in this update** (see above) |
| Staff | Partial | Roles exist; shifts → later |
| Clinic admin | Partial | Multi-clinic, specialties, hours exist; rooms → later |
| Patient portal | Done | — |
| Communication | Partial | Email, WhatsApp exist; SMS → later |
| Reporting | Partial | Summary report exists; charts → **added in this update** (dashboard) |

## 6. AI
| Capability | Status | Missing work |
|---|---|---|
| History summary | Done | — |
| Exam & medication suggestions with accept/reject audit | Done | — |
| Document extraction | Done | — |
| Visit scribe (voice → SOAP, diagnoses, draft Rx) | Missing | **Added in this update**, doctor approves every item |
| Lab interpretation | Missing | Later |
| Patient instructions AR/EN | Partial | Inside follow-ups; standalone later |

## 7. SaaS, UI/UX, production
| Item | Status | Missing work |
|---|---|---|
| Onboarding, plans, entitlements, trial, super-admin | Done | — |
| Payment gateway | Partial | Sandbox provider; live Paymob/Fawry keys needed |
| Feature flags | Missing | Later |
| Monitoring | Done | Prometheus, Grafana, OpenSearch |
| API rate limiting | Partial | Login/register only; general limit later |
| Loading/empty/error states, toasts, dark mode | Done | Skeletons → **added in this update** on new pages |
| Unit & integration tests, CI | Done | `ci.yml`, ~50 backend test classes, frontend tests |
| End-to-end browser tests | Missing | Later |
| Error tracking | Missing | Later (GlitchTip, open source) |

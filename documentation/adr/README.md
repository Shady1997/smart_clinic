# Architecture Decision Records

| ADR | Decision | Status |
|---|---|---|
| [001](001-modular-monolith.md) | Modular monolith first | Accepted |
| [002](002-tenant-context-resolution.md) | Shared MongoDB, server-resolved tenant context | Accepted, implemented |
| 003 | Separate organization and clinic memberships | Accepted, implemented |
| [004](004-global-patient-clinic-scoped-records.md) | Global patient identity, clinic-scoped data | Accepted, implemented |
| 005 | Private object storage for medical files | Accepted |
| 006 | Hybrid AI provider routing | Accepted |
| 007 | Separate patient and clinical-knowledge RAG | Accepted |
| [008](008-doctor-approval.md) | Doctor approval required for clinical decisions | Mandatory |
| 009 | Payment gateway adapters | Accepted |
| 010 | Event-driven background processing (outbox) | Accepted |
| 011 | Arabic and English from day one | Accepted, implemented |
| 012 | Country-specific compliance configuration | Mandatory, partially implemented (CountryRegistry) |
| 013 | Append-only audit records | Accepted, implemented |
| 014 | Responsive web only initially | Confirmed |
| [015](015-consent-and-mfa.md) | Consent records and two-step verification model | Accepted, implemented |
| [016](016-visit-finalization-and-amendments.md) | Visit drafts, finalization and amendments | Accepted, implemented |
| [017](017-document-upload-and-delivery.md) | Document upload validation and delivery | Accepted, implemented |
| [018](018-background-jobs-scanning-ocr.md) | Background jobs, virus scanning and OCR | Accepted, implemented |
| [019](019-appointment-slots.md) | Appointment slots and double-booking prevention | Accepted, implemented |
| [020](020-notifications.md) | Notifications, emails and reminders | Accepted, implemented |
| [021](021-payments.md) | Payment providers, webhooks and prepaid bookings | Accepted, implemented |
| [022](022-realtime-and-urgent-chat.md) | Real-time delivery and paid urgent chat | Accepted, implemented |
| [023](023-medication-safety.md) | Drug data and deterministic prescription safety | Accepted, implemented |
| [024](024-specialty-templates.md) | Versioned specialty templates | Accepted, implemented |
| [025](025-ai-clinical-assistance.md) | AI clinical assistance: routing, consent, citations, review | Accepted, implemented |
| [026](026-follow-up-chatbot.md) | Follow-up chatbot: instruction-only answers and red-flag escalation | Accepted, implemented |
| [027](027-subscriptions.md) | Subscriptions, limits and access on expiry | Accepted, implemented |
| [028](028-platform-administration.md) | Platform administration without patient-data access | Accepted, implemented |
| [029](029-production-readiness.md) | Production safety, data rights and operations | Accepted, implemented |

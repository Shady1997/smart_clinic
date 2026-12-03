# ADR-004: Global patient identity, clinic-scoped data

**Decision.** `patients` holds identity only: encrypted national ID + HMAC search hash, DOB, sex, optional platform account. Each clinic relationship is a `patient_clinic_links` row with that clinic's own demographics copy and MRN. Medical records (next milestones) will be keyed by `clinicId + patientId`.

**Consequences.**
- When a second clinic registers the same national ID, it links to the same identity but sees only what it records itself — not the first clinic's phone, address or history (covered by `TenantIsolationIT`).
- Sharing records across unrelated clinics will require an explicit consent record (SC-048).
- National IDs never appear in URLs; lookup is POST-only and audited.

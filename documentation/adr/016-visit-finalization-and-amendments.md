# ADR-016: Visit drafts, finalization and amendments

**Decision.**
- A visit starts as a `DRAFT` owned by the doctor who opened it. Only that doctor can edit, discard or finalize it; colleagues can read it.
- `VISIT_FINALIZE` is a doctor-only permission (cannot be granted through custom roles). Finalizing requires a chief complaint and an assessment or at least one diagnosis.
- A `FINALIZED` visit is never updated in place. Any doctor in the clinic with `VISIT_FINALIZE` may amend it; each amendment is an immutable `visit_amendments` record with sequence, reason, changed fields and full before/after copies of the clinical content. The visit holds the current content plus `amendmentCount`.
- All edits carry the document version; stale writes return `VERSION_CONFLICT` instead of overwriting a colleague's work.
- Background history (`history_entries`) is never deleted: entries become `RESOLVED` or `ENTERED_IN_ERROR`.
- Examination orders always belong to a visit (clinical context). `origin` distinguishes clinician orders from future AI suggestions a doctor accepted; AI can never place an order itself (ADR-008).
- Clinical content is stored in the record collections only — audit events carry ids and field names, never clinical text.

**Consequences.** The signed original of any visit can be reconstructed from the first amendment's `before`. Specialty templates (Epic 08) will add structured sections to `VisitContent` with a template version, without changing this lifecycle.

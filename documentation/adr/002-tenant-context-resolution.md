# ADR-002: Server-resolved tenant context

**Decision.** Shared database. Every tenant-owned document carries `organizationId` and, where relevant, `clinicId`. The client *selects* a workspace with `X-Organization-Id` / `X-Clinic-Id`; `TenantContextInterceptor` resolves that against membership collections on every request and builds an immutable `TenantContext` (user, org, clinic, country, permissions).

**Rules.**
- JWTs carry identity only — no tenant, role or permission claims — so revocation is immediate.
- Organization roles grant only ORGANIZATION-scope permissions; clinic roles only CLINIC-scope ones. An org owner can open a clinic for administration but gains no clinical permissions without a clinic membership.
- Unknown tenant and forbidden tenant return the same 403; unknown and unlinked patient return the same 404.
- Every denial is written to `audit_logs`.
- Path ids must equal the resolved context (`TenantGuard`).
- Background jobs (coming with the outbox) must carry and re-validate their own tenant context.

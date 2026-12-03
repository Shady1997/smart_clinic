# Request lifecycle

1. `RequestIdFilter` — assigns/propagates `X-Request-Id`, puts it in the log MDC.
2. Spring Security + `JwtAuthFilter` — validates the bearer token, sets `AuthUser` (identity only).
3. `TenantContextInterceptor` — for endpoints annotated `@RequiresTenant` / `@RequiresPermission`: resolves org → clinic → memberships → permissions; rejects and audits on mismatch.
4. Controller → service. Services take `TenantContext` explicitly and query only through scoped finders (e.g. `findByClinicIdAndPatientIdAndStatus`).
5. `GlobalExceptionHandler` — uniform `{ success, error, meta.requestId }` envelope; no stack traces or clinical content.

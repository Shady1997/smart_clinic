# ADR-015: Consent records and two-step verification

## Consent
- One document per decision in `patient_consents`, scoped to patient + clinic. Records are never deleted; withdrawal sets `status=WITHDRAWN` with who, when and how. Granting again creates a new record, so history is complete.
- Staff may record only in-clinic consent (written or verbal). `CLINIC_CONNECTION` is created only by the patient's share code; patients can toggle the optional types themselves.
- Every module that uses patient data beyond direct care must call `ConsentService.hasActive(patientId, clinicId, type)`. The AI router (Epic 09) must check `AI_PROCESSING`, and `EXTERNAL_AI_PROCESSING` before any external provider call.
- Withdrawing consent does not delete clinical records; retention follows the country compliance profile (ADR-012).

## Patient share codes
- 8 characters from a 31-symbol unambiguous alphabet (~8.5×10¹¹ combinations), single use, 15-minute TTL, stored as SHA-256 only, max 10 failed attempts per staff user per 15 minutes. Issuing a new code invalidates earlier unused ones.
- The clinic receives a copy of the patient's own profile — nothing from other clinics.

## Two-step verification
- TOTP (SHA-1, 30 s, 6 digits, ±1 step), secret AES-GCM encrypted, each time step accepted once, 10 single-use recovery codes stored hashed.
- Sign-in with MFA returns a 5-minute `mfa_challenge` token; access and challenge tokens carry a `typ` claim so neither is accepted in place of the other.
- Access tokens carry `mfa=true|false`. Organizations with `requireMfa` reject sessions without it in `TenantContextInterceptor`. Owners cannot enable the policy until their own session is MFA-verified (prevents lock-out). Enabling MFA upgrades the current session; disabling it drops the claim on next refresh.

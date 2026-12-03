# ADR-008: Doctor approval required for clinical decisions

**Decision.** `PRESCRIPTION_APPROVE` and `AI_RECOMMENDATION_APPROVE` are granted only by the `DOCTOR` system role and are rejected in custom roles (`SystemRole.DOCTOR_ONLY`). AI output will be stored immutably and separately from doctor decisions; no AI draft can become a finalized prescription without an explicit approval call by a user holding these permissions.

**Status.** The permission model is in place now so later modules cannot weaken it.

# ADR-025: AI clinical assistance — routing, consent, citations and review

## Principles (blueprint 7)
AI is advisory. It never writes to the medical record, never prescribes and never decides. A doctor reviews each item; only accepted items create records, through the normal services, permissions and audit.

## Routing (`AiRouter`)
1. Organization switch `aiEnabled` must be on, and the patient must have an active **AI processing** consent at this clinic. Otherwise nothing runs.
2. **In-house model** first (OpenAI-compatible endpoint inside our infrastructure): full clinical context, no de-identification needed.
3. **External provider** (Anthropic) only if the organization set `allowExternalAi` **and** the patient has an active **external AI processing** consent. Context is always **de-identified**: names (both scripts), phone numbers (Latin and Arabic-Indic digits), e-mails, national-ID-like numbers, record numbers and exact dates are removed; dates become relative; age is capped at 90+. Free-text scrubbing reduces but cannot eliminate risk, hence the double opt-in.
4. **Demo assistant** (rule-based, no model) only when nothing else is configured; development/testing. Its output is labelled "Demo assistant — not AI" everywhere.

## Context and citations
`PatientContextBuilder` assembles a bounded context from this clinic's records only: the current visit (`C`), active allergies, chronic conditions and current medicines, recent finalized visits, resulted orders, recent prescriptions and machine-extracted document text (`S1…Sn`). National IDs and contact details are never included. Source text is framed to the model as data, not instructions (documents may contain arbitrary text).
`OutputParser` accepts only one JSON object of the expected shape. Citations to records that don't exist are removed and reported; items left without a valid citation are shown as "not backed by the record". Malformed output is rejected entirely.

## Prompts and audit
Prompts are versioned (`history-summary@1`, …). Each request stores routing, model, prompt version, de-identification flag, the list of source records used (not the raw prompt, to avoid duplicating PHI), output, latency and tokens, and each item's decision with who/when/why. `AI_REQUESTED` and `AI_SUGGESTION_ACCEPTED/REJECTED` audit events are written. Per-user rate limit (default 60/hour).

## Acting on suggestions
- **Examinations:** accepting (doctor-only `AI_RECOMMENDATION_APPROVE`) places an order with `origin = AI_SUGGESTED_ACCEPTED` and the suggestion id; the doctor can change priority first.
- **Medicines:** generic names only, no doses. Each is mapped to catalogue products and checked by the deterministic safety engine (ADR-023) before display. Accepting adds the chosen product to the visit's draft prescription, marked AI-suggested, with dosing empty — the doctor must complete it, and finalizing still requires acknowledging any blocking alert.
- **Summary points:** "reviewed" or "not accurate" feedback only.

## Before clinical use
Clinical validation of each task per specialty, evaluation on de-identified local data in Arabic and English, a data-processing agreement and cross-border assessment for any external provider, and monitoring of acceptance rates and unsupported/unknown citations (data already recorded; dashboard planned in Epic 16).

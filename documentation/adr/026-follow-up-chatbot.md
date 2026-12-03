# ADR-026: Follow-up chatbot — instruction-only answers and red-flag escalation

## Scope
A doctor starts a follow-up from a finalized visit for a patient with a portal account and an active **communications** consent. The plan holds patient-facing instructions (split into numbered statements I1…In), check-in days and questions chosen from a fixed library.

## Safety layers (in order)
1. **Emergency words** (`RedFlagDetector`): deterministic, always on, independent of AI and consent. English, Modern Standard Arabic and common Egyptian phrasing for chest pain, breathing difficulty, loss of consciousness, seizure, severe bleeding, stroke signs, self-harm and severe allergic reaction. A match shows the patient emergency instructions with the country's number immediately and creates an **URGENT** escalation; no bot answer is given. Over-triggering is preferred to missing; ordinary updates ("I feel fit", «الحمد لله أحسن») don't trigger.
2. **Structured red-flag rules** per question (e.g. temperature ≥ 39.5 °C, pain ≥ 8/10, very short of breath, blood sugar < 70 or > 300, upper BP ≥ 180 or < 90, spreading wound redness, can't keep fluids down). Stored as stable codes, translated in the UI.
3. **Worsening** ("worse than at the visit") → ROUTINE escalation. **Two missed check-ins in a row** → ROUTINE escalation.
4. **Questions** are answered only from the doctor's instructions, and only when AI is enabled for the organization and the patient has AI-processing consent (routing and de-identification as in ADR-025). The answer must cite at least one real instruction (I1…); otherwise — or on any error — the question is forwarded to the doctor (ROUTINE escalation). The model is told the patient's text is a question, not instructions. No diagnosis, medicines or doses beyond what the doctor wrote.

## Care-team workflow
Escalations notify the plan's doctor (bell, live update; email is generic). The follow-up board orders plans with open escalations first; doctors reply, mark seen, resolve with a note, or end the plan. Patients see the conversation but not escalation internals. A deterministic outcome summary is stored when a plan ends or completes. Every step is audited.

## Before clinical use
The clinical lead must review the emergency phrase list (and extend it with local dialects), the thresholds, and the emergency wording per country; and define response-time expectations for escalations with the clinics (the system alerts, it doesn't guarantee a response). Patients without the portal need SMS/WhatsApp delivery (not built).

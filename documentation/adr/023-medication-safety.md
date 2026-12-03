# ADR-023: Drug data and deterministic prescription safety

## Drug data
- Per-country catalogue (`medication_catalog`), interaction rules (`medication_interactions`) and dataset records (`medication_datasets`: source, version, demo flag). Ingredients are normalised English generic names with pharmacological classes, so rules and allergies can match across brands.
- Data enters only through the CSV importer (platform admin), which upserts by external code and deactivates — never deletes — products missing from a new full release, so existing prescriptions keep their references.
- The repository ships a small **demo** set for development, loaded only with `MEDICATIONS_SEED_DEMO=true`. Every safety check carries the dataset versions and a demo flag, and the UI shows a "not for clinical use" banner while demo data is in use.

## Safety engine
- `SafetyEngine` is pure, deterministic code (no I/O, no AI), fully unit-tested. The blueprint's rule applies: a language model is never the medication safety checker.
- Checks: **allergies** (ingredient and class matching, with English and Arabic allergy aliases; food and environmental allergies recognised and ignored; unrecognised allergy text produces a "check manually" warning), **interactions** between items and with current medicines (recent finalized prescriptions plus "current medication" history entries matched to known ingredients), **duplicate therapy**, **unverified free-text items**, and **missing data** — if catalogue or interaction data isn't loaded, a BLOCKING alert says so. A check that can't run never counts as passed.
- Levels: BLOCKING (allergy match, contraindicated or major interaction, missing data) · WARNING (moderate interaction, duplicate, unverified item, unmatched allergy) · INFO (minor interaction, demo data, unidentified current medicine).

## Prescriptions
- Assistants and doctors draft (`PRESCRIPTION_CREATE/EDIT`); only doctors finalize (`PRESCRIPTION_APPROVE`, never grantable to custom roles). Every item needs dose, route, frequency and duration, set by a clinician.
- Finalizing re-runs all checks on the server. Each BLOCKING alert must be acknowledged with a reason of at least 3 characters; the alerts, the dataset versions and the reasons are stored with the prescription. Without them the API returns 409 with the alerts.
- Finalized prescriptions are immutable; corrections are cancel (with reason) and re-prescribe. Patients see finalized prescriptions without the internal safety data.
- Not included yet: dose-range checks (need licensed dosing data), pharmacy availability, and national e-prescription transmission. These are country-specific integrations.

## Before clinical use
Import licensed data for each launch country, have a clinical pharmacist review the rule set and the allergy aliases, and run a clinical safety validation, as the blueprint requires for clinical decision support.

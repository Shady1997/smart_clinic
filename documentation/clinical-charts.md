# Clinical charts (Phase 4)

The patient record has a **Charts** tab with four charts, a **Lab trends** tab, a **Referrals** tab, and a header card
under the patient's name. This page explains what each one does and what a clinic must check before relying on it.

## Dental chart
FDI numbering (11–48 adult, 51–85 baby teeth), shown as you face the patient. Each tooth keeps a condition, the
surfaces involved (M, D, O, B, L) and a note; every change is kept in the chart's history and in the audit log.
Dental clinics (specialty `DENTISTRY`) open the Charts tab on the teeth.

## Growth charts (birth to 5 years)
Weight-for-age, length/height-for-age and head-circumference-for-age percentiles with the WHO LMS method.
Weight and height typed into visit vital signs are plotted too.

**Important — install the official tables.** The app ships with a *built-in approximation* of the WHO standards
(anchor months, interpolated between them). It is close, but not the official data, and the screen says so with a
yellow note until the official tables are installed. To install them:

1. From the WHO Child Growth Standards site (who.int → Child growth standards → Standards → Weight-for-age,
   Length/height-for-age, Head circumference-for-age), download the **"Expanded tables" with z-scores** for boys and
   girls (six files; they include the columns `Day`, `L`, `M`, `S`).
2. Open each in a spreadsheet and save it as tab-separated text with these names:
   `wfa-boys.txt`, `wfa-girls.txt`, `lhfa-boys.txt`, `lhfa-girls.txt`, `hcfa-boys.txt`, `hcfa-girls.txt`.
3. Either copy them into `backend/smart-clinic-api/src/main/resources/growth/who/` and rebuild
   (`bash deploy/k8s/k8s.sh deploy` or the Docker build), **or** mount a folder into the API container and set
   `GROWTH_TABLES_DIR=/that/folder` in `.env`.
4. The API log says `Using the official WHO growth tables`. The yellow note disappears.

All six files must be present; otherwise the approximation stays in use (and the log says which were missing).

## Vaccinations
Each clinic has a routine schedule (Settings → Vaccine schedule). It starts as a **generic example** that the screen
flags until someone saves the clinic's own schedule — check it against the Ministry of Health and Population schedule
(the Egyptian compulsory schedule, or your country's) before relying on due/overdue dates.
Doses can be recorded as given here, given elsewhere, refused or not given for a medical reason. Recording a dose
"given here" can take one unit out of stock (earliest expiry first). Patients see their own and their children's
vaccinations in the portal.

## Body diagram
Front and back outline; tap to add pain (0–10), rash, wound, swelling and so on. Marks stay until resolved.

## Lab trends and critical results
Every numeric lab value is plotted per test over time with its reference range.
**Critical limits** (Lab → Critical → Critical limits) start from common adult values (potassium, sodium, glucose,
haemoglobin, platelets, white cells, INR, calcium). Check them with your laboratory and save your own — the screen
warns until you do. A limit only applies when the result uses the same unit (e.g. glucose mg/dL vs mmol/L).
When a result crosses a limit: the order is flagged, the ordering doctor gets a notification and an urgent task, and
the result stays on the Critical list until a doctor writes what was done.

## Referral letters
Prefilled from the record (reason, history, findings, diagnoses, medicines, allergies, recent results); the doctor
edits, then signs and issues it (doctors only). Issued letters are numbered (`REF-2026-00001`), can't be changed,
print as A4, and appear in the patient's portal.

## Patient header and diagnosis timeline
Under the name: age, chronic conditions, alerts (critical results, abnormal results in 90 days, overdue vaccines,
open tasks, body marks), current medicines, last visit, next appointment and latest vital signs.
The Patient 360 tab starts with every diagnosis on its own line over time.

## Stock: suppliers, purchase orders, transfers
Stock now has tabs for purchase orders (draft → placed → received in one or more deliveries, with batch numbers and
expiry dates), suppliers (shared by the organization's clinics) and transfers between clinics (units leave earliest
expiry first and are added at the other clinic when it confirms arrival; the sender can take back a transfer that
hasn't arrived).

## AI history
How often each AI task is used, how often doctors accept its suggestions (by task and by doctor), suggestions without
a source, speed, and the latest requests.

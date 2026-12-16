# Smart Clinic SaaS

A clinic platform for the MENA market, fully in Arabic and English. It serves independent doctors (with one clinic or several, e.g. Cairo **and** Alexandria) and medical groups. It covers patient records, appointments with online booking and payment, urgent paid chat, prescriptions with safety checks, AI assistance, follow-up after visits and subscriptions.

> **Demo/pilot use:** the default setup uses demo drug data, a demo AI and a test payment page. Don't enter real patient data until you've gone through the go-live checklist in [documentation/features-and-tests.md](documentation/features-and-tests.md).

**Contents**
1. [What you need](#1-what-you-need)
2. [Install on Windows](#2-install-on-windows)
3. [Install on Linux (Ubuntu)](#3-install-on-linux-ubuntu)
4. [Configure everything in one file (.env)](#4-configure-everything-in-one-file-env)
5. [Start, stop and update](#5-start-stop-and-update)
6. [Public HTTPS address with ngrok](#6-public-https-address-with-ngrok)
7. [First steps as a doctor (incl. several clinics)](#7-first-steps-as-a-doctor)
8. [Patient flow: online booking, online payment, urgent chat](#8-patient-flow-online-booking-online-payment-urgent-chat)
9. [Tests](#9-tests)
10. [Troubleshooting](#10-troubleshooting)
11. [More documentation](#11-more-documentation)

---

## 1. What you need

Everything runs in **Docker**. You don't need to install Java, Maven, Node or MongoDB yourself.

| | Minimum | Recommended |
|---|---|---|
| RAM | 8 GB (Docker gets 6 GB) | 16 GB (+8 GB if you run Ollama AI) |
| Disk | 15 GB free | 30 GB |
| OS | Windows 10/11 (64-bit), Ubuntu 22.04/24.04 or other Linux with Docker | |
| Internet | Needed for the first build (downloads ~2 GB) | |

The first build takes 10–20 minutes. Later starts take under a minute.

---

## 2. Install on Windows

**Step 1. Turn on WSL 2** (the Linux layer Docker uses).
Open **PowerShell as Administrator** (Start → type *PowerShell* → right-click → *Run as administrator*), then run:
```powershell
wsl --install
```
Restart the PC when asked. If it says WSL is already installed, run `wsl --update` instead.

**Step 2. Install Docker Desktop.**
1. Download it from **docker.com/products/docker-desktop**, install it with the *Use WSL 2* option ticked, and start it.
2. Wait until the whale icon in the taskbar says *Docker Desktop is running*.
3. Optional, but recommended on 8 GB PCs: limit the memory WSL uses. Create the file `C:\Users\<you>\.wslconfig` containing:
   ```
   [wsl2]
   memory=6GB
   ```
   Then run `wsl --shutdown` and restart Docker Desktop.

**Step 3. Get the project.**
Unzip `smart-clinic-saas.zip`, for example to `C:\smart-clinic-saas`. Open **PowerShell** in that folder: in File Explorer, open the folder, click the address bar, type `powershell` and press Enter.

Check that Docker works:
```powershell
docker version
docker compose version
```

**Step 4. Create the config file.**
```powershell
.\scripts\configure.ps1
```
If Windows says running scripts is disabled, use:
```powershell
powershell -ExecutionPolicy Bypass -File .\scripts\configure.ps1
```
This creates `.env`, the single config file (see [section 4](#4-configure-everything-in-one-file-env)). Open it with `notepad .env` if you want to change anything. The defaults work as they are.

**Step 5. Start.**
```powershell
docker compose up -d --build
docker compose ps
```
Wait until `api` shows **(healthy)**. Then open:

| What | Address |
|---|---|
| The app | http://localhost:3000 |
| Emails sent by the app (Mailpit) | http://localhost:8025 |
| API documentation | http://localhost:8080/api/v1/docs |

---

## 3. Install on Linux (Ubuntu)

**Step 1. Install Docker and the tools.**
```bash
sudo apt-get update
sudo apt-get install -y ca-certificates curl unzip openssl git
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER
```
Log out and back in (or run `newgrp docker`) so `docker` works without `sudo`. Then check:
```bash
docker version && docker compose version
```

**Step 2. Get the project.**
```bash
unzip smart-clinic-saas.zip && cd smart-clinic-saas
```

**Step 3. Create the config file.**
```bash
bash scripts/configure.sh
nano .env            # optional: change settings (section 4)
```

**Step 4. Start.**
```bash
docker compose up -d --build
docker compose ps    # wait until "api" is (healthy)
```
Open http://localhost:3000 (or `http://<server-ip>:3000` from another PC; see [Troubleshooting](#10-troubleshooting)). Emails appear at http://localhost:8025.

> **VirtualBox VM:** forward the ports in *Settings → Network → Adapter 1 (NAT) → Port Forwarding*: host 3000 → guest 3000, and 8025 → 8025. Or skip that and use ngrok ([section 6](#6-public-https-address-with-ngrok)), which works from any device.

---

## 4. Configure everything in one file (.env)

**All settings live in one file: `.env` in the project root.** Every setup reads it: local, ngrok and cloud server. `scripts/configure.sh` (Linux) and `scripts/configure.ps1` (Windows) create it from the fully commented template [`.env.example`](.env.example). Running them again is safe: they only fill in missing secrets and never change values you set.

After editing `.env`, apply the change by running the same start command again (`docker compose up -d`, or `tunnel.sh up` / `tunnel.ps1 up` for ngrok). Only the containers whose settings changed restart.

> `.env` contains your secret keys. It's excluded from git. **Keep a backup copy** (password manager or USB): if you lose `FIELD_ENCRYPTION_KEY`, encrypted patient fields can't be read again.

### 4.1 Email: Mailpit (default) or Gmail

- **Default (Mailpit):** nothing is delivered. Every email (verification, invitations, reminders, receipts) appears at http://localhost:8025. This is ideal for testing.
- **Real emails with a Gmail account:**
  1. Turn on **2-Step Verification** for the Google account: myaccount.google.com → Security.
  2. Create an **App Password**: myaccount.google.com/apppasswords → name it *Smart Clinic* → copy the 16 letters.
  3. In `.env`, replace the email section with:
     ```
     MAIL_TRANSPORT=smtp
     MAIL_FROM=Smart Clinic <yourname@gmail.com>
     SMTP_HOST=smtp.gmail.com
     SMTP_PORT=587
     SMTP_USERNAME=yourname@gmail.com
     SMTP_PASSWORD=abcdefghijklmnop
     SMTP_AUTH=true
     SMTP_STARTTLS=true
     ```
     `MAIL_FROM` must be the same Gmail address. The password is the App Password without spaces, not your normal password.
  4. Optional: `REQUIRE_EMAIL_VERIFICATION=true`, so new accounts must confirm their email.
  5. Restart the stack. Gmail allows about 500 emails per day; other SMTP providers (Brevo, Outlook, Mailgun…) work the same way.

### 4.2 AI assistant: demo, Ollama, OpenAI or Claude

The app tries the providers in this order: **your own model (Ollama)**, then an **external provider (OpenAI or Claude)**, then the **demo rules**. An external provider is only used when both of these are true:
- the organization switched on *Allow external AI providers* (in **Settings**);
- the patient has given consent for external AI.

Names and identifiers are always removed before anything is sent. Doctors must accept every suggestion; nothing enters the record by itself.

| Option | Settings in `.env` |
|---|---|
| **Demo** (default; rule-based, not real AI, labelled "demo") | `AI_DEMO_ENABLED=true` |
| **Ollama in Docker** (free, private, needs ~8 GB extra RAM) | `COMPOSE_PROFILES=ollama`, `AI_INTERNAL_ENABLED=true`, `AI_INTERNAL_BASE_URL=http://ollama:11434`, `AI_INTERNAL_MODEL=llama3.1:8b`. After starting, download the model once: `docker compose exec ollama ollama pull llama3.1:8b` |
| **Ollama installed on your PC** | same, but `AI_INTERNAL_BASE_URL=http://host.docker.internal:11434` and leave `COMPOSE_PROFILES` empty |
| **OpenAI** | `AI_EXTERNAL_ENABLED=true`, `AI_EXTERNAL_PROVIDER=openai`, `AI_EXTERNAL_API_KEY=sk-...` (platform.openai.com → API keys). Optional: `AI_EXTERNAL_MODEL=gpt-4o-mini` |
| **Claude** | `AI_EXTERNAL_ENABLED=true`, `AI_EXTERNAL_PROVIDER=anthropic`, `AI_EXTERNAL_API_KEY=sk-ant-...` (console.anthropic.com). Optional: `AI_EXTERNAL_MODEL=claude-sonnet-4-6` |

Once a real model is configured, set `AI_DEMO_ENABLED=false`. In the app:
- **Settings → AI assistance for doctors** turns AI on for the organization, and **Allow external AI providers** permits OpenAI/Claude;
- each patient needs the **AI decision support** consent (plus **External AI providers** for OpenAI/Claude).

The **Admin → System** page shows which provider is active.

### 4.3 Online payments: sandbox, Paymob, Stripe

- **Sandbox (default).** A built-in test checkout page: press *Pay (test)* or *Simulate a declined card*. No real money is involved. It's the best way to try the full booking and chat flow.
- **Paymob (Egypt, EGP).**
  1. Set `PAYMOB_ENABLED=true` with the secret key, public key, HMAC secret and integration ids from your Paymob dashboard.
  2. In Paymob, set the transaction callback to `https://<your public address>/api/v1/payments/webhooks/paymob`.
- **Stripe (other currencies).**
  1. Set `STRIPE_ENABLED=true`, `STRIPE_SECRET_KEY` and `STRIPE_WEBHOOK_SECRET`.
  2. In the Stripe dashboard, add the webhook `https://<your public address>/api/v1/payments/webhooks/stripe` with these events: `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `checkout.session.async_payment_failed` and `checkout.session.expired`.
- **Before going live:** real gateways must reach the webhook, so use ngrok ([section 6](#6-public-https-address-with-ngrok)) or a cloud server. Set `PAYMENT_SANDBOX_ENABLED=false` once a real gateway works.
- **Slot hold:** `PAYMENT_CHECKOUT_EXPIRY` (default 15 minutes) is how long a slot stays held while the patient pays.

### 4.4 Notifications

| Setting | Meaning |
|---|---|
| `REMINDER_HOURS_BEFORE=24` | Appointment reminder this many hours before the visit, sent in the app and by email |
| `NOTIFY_EMAIL_ENABLED=true` | Master switch for notification emails. Account emails (verification, password reset, invitations) are always sent |
| `NOTIFY_DEFAULT_EMAIL_CATEGORIES=` | Categories emailed to people who haven't chosen their own: `APPOINTMENTS,CLINICAL,ACCOUNT,BILLING,CHAT,FOLLOWUP`. Empty means all except ACCOUNT. Each user can change this on their notifications page (bell icon → see all) |
| `NOTIFY_RETENTION_DAYS=90` | In-app notifications older than this are deleted |

### 4.4a Protecting sign-in and sign-up (reCAPTCHA and IP blocking)

- **IP blocking is on by default.** When one public IP makes **10 failed sign-ins or sign-ups within 15 minutes**, that IP cannot sign in or sign up for **1 hour**. The person sees *"Too many failed attempts from your network…"* with the minutes left.
  - Successful sign-ins are not counted, so a whole clinic on one internet connection signs in normally.
  - Addresses on your own network (192.168.x.x, 10.x.x.x, and this computer) are never blocked.
  - To lift a block early: sign in as the super-admin → **/admin → Blocked IPs → Unblock**.
  - Change the numbers in `.env` (`AUTH_MAX_ATTEMPTS`, `AUTH_ATTEMPT_WINDOW`, `AUTH_BLOCK_DURATION`). Put your clinic's own IP in `AUTH_IP_ALLOWLIST` so it is never blocked.
- **reCAPTCHA ("I'm not a robot")** on the sign-in and sign-up pages:
  1. Open <https://www.google.com/recaptcha/admin/create>, choose **Challenge (v2) → "I'm not a robot" Checkbox**.
  2. Under **Domains**, add your public address without `https://` (for example `customary-cocoa-enclosure.ngrok-free.dev`) and `localhost`.
  3. Put the keys in `.env`: `RECAPTCHA_ENABLED=true`, `RECAPTCHA_SITE_KEY=…`, `RECAPTCHA_SECRET_KEY=…`. Then restart (`bash deploy/ngrok/tunnel.sh up`, or `docker compose up -d`).
- Sign-in and sign-up also keep the general per-minute limit (`RATE_LIMIT_AUTH_PER_MINUTE`) and the per-account lock after repeated wrong passwords.
- Large network floods (DDoS) must be stopped before they reach your computer, by ngrok or a service such as Cloudflare. These protections stop password guessing and fake sign-ups.

### 4.4b WhatsApp confirmations and reminders

**No setup needed for the basic version:** on **Appointments**, each booked patient has a green WhatsApp button. It opens WhatsApp (phone or web) with a ready reminder in the patient's language; the receptionist just presses *Send*.

**Automatic messages** (booking confirmation + reminder before the visit) use Meta's WhatsApp Business Cloud API:
1. Create a Meta Business account at business.facebook.com and add your clinic's number in **WhatsApp Manager**.
2. At developers.facebook.com → your app → **WhatsApp → API Setup**, copy the **Phone number ID** and create a permanent **access token** (System user → Generate token → `whatsapp_business_messaging`).
3. In WhatsApp Manager → **Message templates**, create two *Utility* templates, `appointment_confirmation` and `appointment_reminder`, each with 4 values: `{{1}}` patient, `{{2}}` doctor, `{{3}}` clinic, `{{4}}` date and time. Wait for approval.
4. In `.env` set `WHATSAPP_ENABLED=true`, `WHATSAPP_PHONE_NUMBER_ID=…`, `WHATSAPP_ACCESS_TOKEN=…` (and the template names/languages if different), then `docker compose up -d`.
5. In the app: **Clinic web page → WhatsApp confirmations and reminders** → on.

Messages go **only** to patients who agreed: the receptionist ticks *"The patient agrees to … WhatsApp"* when registering them, and patients tick *"Send me … on WhatsApp"* when booking online. To try without Meta, use `WHATSAPP_PROVIDER=log` (messages are written to the API log).

### 4.4c Daily backup

The `backup` container saves the database and uploaded files **every day** into the `backups/` folder of the project (`BACKUP_DIR`), at `BACKUP_HOUR` (UTC) and keeps `BACKUP_KEEP_DAYS` days (default 14). It also makes one copy a few minutes after starting. Copy that folder off the computer regularly (USB / Google Drive).

Restore a database copy (this **replaces** the current data):
```bash
docker compose cp backups/db-<date>.archive.gz mongo:/tmp/db.gz
docker compose exec mongo mongorestore --drop --gzip --archive=/tmp/db.gz
```
The organization owner can also download all of the organization's data at any time: **Settings → Download all data** (a ZIP of JSON files).

### 4.4c What's on each page (December 2026 update)

- **Today (dashboard):** today's appointments, the waiting room with how long each patient has waited and a *Start visit* button, today's income, new patients this month, follow-up alerts, and charts of the last 14 days.
- **Appointments:** switch between *Day* and *Week*. In the week view, click an empty hour to book, or an appointment to check in, start the visit, reschedule or open the patient.
- **Search:** the box in the top bar finds a patient from any page (press Ctrl+K).
- **Patient → Patient 360:** allergies, conditions, current medicines and last vital signs, with everything else in one dated list you can filter.
- **Visit → AI scribe:** tick that the patient agreed, press *Start recording*, talk normally, press *Finish*, then *Draft the note*. Add each part you agree with to the visit. Needs AI switched on (Settings) and the patient's AI consent; speech needs the `voice` service (4.4d). You can also type or paste notes.
- **Prescription → Saved sets:** *Save as set* keeps the current medicines; one click adds a set to the next prescription.
- **Lab & imaging:** everything waiting for a result. *Enter result* → pick a panel (CBC, diabetes, lipids…) → type values; high/low are marked automatically.
- **Stock:** add items, *Receive* deliveries with batch and expiry, *Give out* (earliest expiry first), correct after counting, see the stock card. Cards at the top show low, expiring and expired stock.
- **Insurance:** add companies (usual share %), add each patient's insurance on their page (member number, plan, dates), create a claim there, then follow it: submitted → approved / partly / rejected → paid.

### 4.4c-2 Added in Phases 2–5 (December 2026)

- **Billing:** service catalog and price lists, patient invoices with balances and instalments, printable A4 invoices, ETA e-receipts (off until you register — `ETA_ENABLED`).
- **Reception:** queue numbers, TV board and QR self check-in, online intake forms, family/guardian accounts, CSV/Excel import, patient merge and tags.
- **Growth:** automations (reminders, recalls, tasks) and staff tasks, SMS (off until you choose a gateway), surveys and public reviews, clinic website with your own domain and an assistant, WhatsApp check-in buttons.
- **Clinical:** dental chart, growth percentiles, vaccinations, body diagram, referral letters, lab trends and critical-result alerts, suppliers / purchase orders / transfers between branches, AI history, patient header card and diagnosis timeline — see [documentation/clinical-charts.md](documentation/clinical-charts.md) (install the official WHO growth tables and check the example vaccine schedule and critical limits before clinical use).
- **Integrations and platform:** API keys, webhooks, FHIR R4, single sign-on (OpenID Connect / Keycloak), emergency (break-glass) access, DICOM viewer (Orthanc + OHIF), clinic insights, knowledge base, help tickets, feature flags — see [documentation/integrations.md](documentation/integrations.md).

### 4.4d Voice assistant and video calls (open source only)

- **Voice assistant** — the doctor opens **Voice assistant**, presses **Speak** and says, for example, «من السبت للخميس من 5 لـ 10 بالليل والجمعة إجازة», «إجازة من 20 لحد 25 ديسمبر», «مدة الكشف 20 دقيقة», «سعر الكشف 300», «ضيف سكرتيرة sara@gmail.com» or "Sunday to Thursday 9am to 5pm". The list of understood changes appears with tick boxes; nothing is saved until **Apply**. Speech-to-text is **Whisper** (MIT licence) running in your own Docker: set `VOICE_ENABLED=true` and add `voice` to `COMPOSE_PROFILES` in `.env`, then `docker compose up -d`. The first start downloads the model (~500 MB for `small`). Without it, the doctor can type the same sentences.
- **Video calls** — in an open urgent chat, the doctor or the patient presses **Video call**; the other side gets a ringing screen with **Answer / Decline**. Video goes directly between the two browsers (WebRTC, encrypted) and isn't recorded; the chat shows "Video call · 5:12". Calls are possible only while the chat is open. If calls connect on Wi-Fi but fail on some mobile networks, run the open-source **coturn** relay: add `turn` to `COMPOSE_PROFILES`, set `CALL_TURN_URLS=turn:<public IP>:3478` and a long `CALL_TURN_SECRET`, and open port 3478 (UDP+TCP) and 49160–49200 (UDP).
- Camera and microphone work only on **https** pages (the ngrok address) or on `localhost`; the browser asks permission the first time.

### 4.5 Other settings

All of these are in `.env`:
- **Admins:** `PLATFORM_ADMIN_EMAILS` lists super-admins (sign up with that email to get `/admin`). `PLATFORM_ADMIN_REQUIRE_MFA` makes them use an authenticator app.
- **Uploads:** `SCANNER_TYPE` turns the ClamAV virus scan on or off, and `MAX_UPLOAD_SIZE` sets the upload limit.
- **OCR:** `OCR_LANGUAGES` sets the languages used to read scanned documents.
- **Drug data:** `MEDICATIONS_SEED_DEMO` loads the demo drug list.
- **Rate limits:** `RATE_LIMIT_AUTH_PER_MINUTE` caps sign-in and registration attempts per minute.

**Plans and prices** are in `backend/smart-clinic-api/src/main/resources/billing/plans.json`. They are placeholders; set your own.

---

## 5. Start, stop and update

The commands are the same on Windows (PowerShell) and Linux:

| Task | Command |
|---|---|
| Start (and rebuild after an update) | `docker compose up -d --build` |
| Status | `docker compose ps` |
| Follow the backend log | `docker compose logs -f api` |
| Apply `.env` changes | `docker compose up -d` |
| Stop (data is kept) | `docker compose down` |
| Stop and **delete all data** | `docker compose down -v` |

**Update to a new version:**
1. Keep your `.env` (copy it somewhere).
2. Unzip the new version over the folder, or into a fresh folder, and put `.env` back.
3. Run `docker compose up -d --build`.

Your data lives in Docker volumes, so it survives updates.

---

## 6. Public HTTPS address with ngrok

ngrok gives the app, running on your PC or VM, a fixed public `https://` address. You can open it from phones and other computers, and payment gateways can reach it. It needs no router or port-forwarding changes. The public copy runs as a separate stack with its **own empty database**, so your local test data stays private.

**Step 1. Get your free ngrok details.** Sign up at **dashboard.ngrok.com**. You need two things:
- your **Authtoken** (Getting Started → Your Authtoken);
- your free static domain (**Domains**), e.g. `customary-cocoa-enclosure.ngrok-free.dev`.

Don't run the `ngrok` commands that the dashboard shows; the project runs ngrok for you.

**Step 2. Set up once.** It asks for the token, the domain and your admin email, and saves them in `.env`.
```bash
bash deploy/ngrok/tunnel.sh setup          # Linux
```
```powershell
.\deploy\ngrok\tunnel.ps1 setup            # Windows
```

**Step 3. Start.** This stops the local stack, then builds and starts the public one.
```bash
bash deploy/ngrok/tunnel.sh up             # Linux
```
```powershell
.\deploy\ngrok\tunnel.ps1 up               # Windows
```
It prints your address: open `https://<your-domain>` on any device. The first visit shows an ngrok notice page; click **Visit Site**.

**Everyday commands:** use `url`, `status`, `logs api`, `down` and `up` with the same script. Linux also has `backup` (database, documents and `.env` to `~/backups`).

**Things to know:**
- **Go back to the local stack:** run `tunnel.sh down` (or `tunnel.ps1 down`), then `docker compose up -d`.
- **Uptime:** the address works only while the PC/VM is on. On VirtualBox use *Start → Headless Start*, and turn off sleep in Windows.
- **Free-plan limits:** one static domain and a monthly traffic allowance, which is fine for demos.
- **Keep your token private:** if it was ever shared, reset it on the ngrok dashboard and update `NGROK_AUTHTOKEN` in `.env`.

A free cloud server with automatic HTTPS is also possible: [documentation/hosting-oracle-free.md](documentation/hosting-oracle-free.md).

### 6.1 Kubernetes (K3s) — several copies of the app, open-source parts only

The same app can run on Kubernetes: two or more API copies, a MongoDB replica set with sign-in, RabbitMQ for live
updates between copies, SeaweedFS for files, Valkey, ClamAV and a daily backup. It uses the same `.env`, and your
paid-service settings are passed on unchanged. On the WSL VM:

```bash
bash deploy/ngrok/tunnel.sh down     # stop the Docker setup first (data kept)
bash deploy/k8s/k8s.sh install       # once
bash deploy/k8s/k8s.sh deploy        # build and start; same ngrok address
bash deploy/k8s/k8s.sh migrate       # optional: copy the Docker data in (Docker must be running for this)
```

Full guide, settings and troubleshooting: [deploy/k8s/README.md](deploy/k8s/README.md).

---

## 7. First steps as a doctor

> **Several doctors in one organization:** the owner opens **Doctors**, presses **Add a doctor**, enters the doctor's email, ticks the clinics and picks a position (Head of department, Consultant, Specialist, General practitioner, Resident, Visiting doctor). The doctor joins from the email. Patients see each doctor with position and specialty and choose the doctor when booking.
> **Light or dark:** the sun/moon button in the top bar switches between light, dark and "same as device".

1. **Register** at `/register` as *An independent doctor* (or *A medical organization*), then set up your practice: country, organization name and first clinic (e.g. *Cairo*).
2. **Working hours:** go to **Appointments → Working hours** and add periods for each day. For evening clinics, choose **12:00 AM** as the end time to work until midnight. On the same page:
   - set the **appointment length**;
   - set the **consultation fee**;
   - switch on **Patients can book online from their portal**;
   - optionally switch on **Patients must pay online to confirm an online booking**.
3. **Add more clinics** (e.g. *Alexandria*): open **Clinics** in the menu, press **Add clinic**, fill in the name, city and area, then **Save changes**.
   - Press **Open this clinic** (or use your name at the top) to switch clinics.
   - Each clinic has its own patients, appointments and working hours. Set the hours in each one.
   - A patient can never be booked with you at the same time in two clinics.
   - How many clinics you can have depends on the plan: trial, Solo and Clinic allow up to 3; Medical group allows 10.
4. **Online discount and the clinic directory:**
   - In **Working hours**, set **Online booking discount** (0–50 %, e.g. 10). Patients who book online pay the reduced price, and the page shows a preview (e.g. "270 EGP instead of 300 EGP").
   - Every clinic appears in the patients' **Find a clinic** directory by default. To hide one, open **Clinics → Edit clinic** and switch off **Show in the patients' clinic directory**.
5. **Urgent chat:** go to **Urgent chat → Chat settings** and switch on *Offer urgent chat*. Set the price (empty means free), how long a chat stays open and your usual reply time, then switch on *Taking new chats now*.
6. **Staff and permissions:**
   - **Invite:** go to **Staff → Invite staff member** to add an assistant or receptionist by email. They receive an invitation link.
   - **Custom roles:** **Staff → Roles & permissions → New role** builds your own role by ticking permissions, grouped as Patients, Appointments, Medical records, Chat and follow-up, Payments, and Clinic administration. Example: *Senior receptionist* = see patients + book appointments + see payments.
   - **Assign roles:** on **Staff**, press **Roles** next to a person to give them built-in or custom roles, or **Suspend** them. Changes apply straight away.
   - **Rules that always apply:** you can only grant permissions you have yourself, and finalizing visits, approving prescriptions and accepting AI suggestions always stay with doctors.
7. **Security:** turn on two-step verification under **Security**.
8. **Your public profile (optional, recommended):** menu **My public profile**. Add a photo (optional), title (د. / Dr.), the name shown to patients, specialty, a one-line description, years of experience, about you, degrees, services and languages. Press **Save draft** any time. Press **Preview as patients see it** — a window shows your card exactly as patients will see it, with your price and hours. Press **Accept and publish**, or **Edit** to go back. Patients only ever see the published version.
9. **Clinic web page:** menu **Clinic web page**.
   - **Visible to patients** — the hide/unhide switch. A hidden clinic disappears from *Find a clinic* and its web page stops working; staff and existing patients are not affected. The same switch is on **Clinics** next to the current clinic.
   - **Web address** — e.g. `your-address/c/smile-dental`. Copy it, open it, or show the **QR code** to print for the reception.
   - **Logo and clinic photo** — both optional (JPG/PNG/WebP, up to 2 MB, virus-scanned).
   - Tagline, about, extra **specialties** (patients searching any of them find you), services, facilities, insurance, WhatsApp number, map link and directions.
   - **Preview as patients see it → Accept and publish**, exactly like the doctor profile.
   - Patients open the page without an account; **Book online** asks them to sign in or sign up as a patient and then continues the booking.
10. **Cash desk (الخزنة):** menu **Cash desk**.
    - **Receive payment** (cash, card, mobile wallet, InstaPay, bank transfer) prints a numbered receipt. From **Appointments**, the **Collect payment** button fills in the patient, doctor and price; the appointment then shows *Paid · receipt N*.
    - **Record expense** (rent, salaries, supplies…). Mistakes are **voided with a reason**, never deleted.
    - At the end of the day: **Close the day**, type the cash you counted; the difference (over/short) is saved and the day is locked.
    - Receptionists can use the cash desk; reports are for doctors, managers and accountants (change it in **Roles & permissions**).
11. **Reports:** menu **Reports** — money received at the clinic and online, expenses, net, appointments, visits and new patients, per day, per doctor, per payment method and per category. **Download (Excel/CSV)** for your accountant.
12. **Printed prescriptions** show your clinic logo, your title, name and specialty from your published profile.

---

## 8. Patient flow: online booking, online payment, urgent chat

### 8.1 Create the account and connect to the clinic (once per clinic)
1. The patient opens the app, chooses **Create an account** and picks **A patient**, then signs in.
2. On **My health profile** they fill in name, mobile, date of birth and so on, then press **Save changes**.
3. At the clinic's reception, the patient presses **Show my code** under *Connect to a clinic*. It's an 8-character code, valid for 15 minutes and usable once.
4. The receptionist or doctor opens **Patients → Connect with code** and types the code. The patient's profile is now linked to that clinic, and the clinic appears under **My clinics** in the patient's portal.
5. If the doctor also works in Alexandria, the patient repeats steps 3–4 there. Each clinic only sees what it records itself.

### 8.2 Find a clinic and book (no code needed)
1. In the patient portal, press **Find a clinic** (the banner at the top of *My health profile*).
2. Filter by **city**, **area**, **specialty** or clinic name. Optionally switch on *Only clinics that take online bookings*.
3. Each clinic card shows the address, specialty and starting price. When the doctor gives an online discount, it shows **"10% off online"** with the regular price struck through.
4. Press **Book an appointment**, then choose the doctor and a free time. The dialog shows the fee, the online price and the saving (e.g. "Save 10% (30 EGP) by booking online").
5. Press **Clinic page** on a card to see the clinic's full page (doctors' photos and profiles, hours, map, WhatsApp). Patients can also open a clinic's page directly from a link or QR code the clinic shares.
6. The first time at a clinic, the patient ticks **"I agree to share my profile with … "**. This connects their profile to that clinic, exactly like showing a code at reception, and the consent is recorded.
   They can also tick **Send me booking confirmations and reminders on WhatsApp**.
7. Payment and confirmation then work as in 8.4. The clinic appears under **My clinics** from now on. The discounted price is saved on the appointment, so reception charges the same amount at the clinic.

### 8.3 Book from "My clinics"
1. Under **My clinics**, the patient presses **Book appointment** next to the clinic.
2. They choose the **doctor**, then a **day**, then one of the free **times**. Only times inside the doctor's working hours are shown, minus already-booked times and the minimum notice. Optionally they add the reason for the visit.
3. The dialog shows the **consultation fee** and either *pay at the clinic* or *pay online to confirm*.
4. **No online payment required:** the patient presses **Book**. The appointment is confirmed immediately, the patient gets a notification and email, and the doctor is notified of the online booking.
5. **Online payment required:** see 8.4.
6. A reminder arrives `REMINDER_HOURS_BEFORE` hours before the visit. The patient can cancel from **My upcoming appointments**. If they cancel before the doctor's refund cut-off, the payment is refunded automatically; if the clinic cancels, it's always refunded.
7. At the clinic, staff press **Check in** and then **Start visit**.

### 8.4 Pay online
1. The patient presses **Pay and book**. The time is **held** for `PAYMENT_CHECKOUT_EXPIRY` (15 minutes), so nobody else can take it.
2. The patient is taken to the checkout:
   - **Sandbox:** a test page. **Pay (test)** succeeds; **Simulate a declined card** fails.
   - **Paymob or Stripe:** the real card or wallet page.
3. After paying, the patient returns to *Payment received*. The appointment is confirmed **only when the gateway's signed webhook arrives**, never by the browser redirect alone. If the page says it's still checking, the patient can close it; the appointment updates by itself.
4. **Not paid in time, or declined:** the hold is released and the patient can book again. If they closed the page, **Pay now** appears next to the appointment while the hold lasts.
5. Receipts are listed under **My payments**. The clinic sees all payments under **Payments** and can issue full or partial refunds.

### 8.5 Urgent chat (paid or free)
1. Under **My clinics**, the patient presses **Urgent chat**. The list shows the doctors who offer it, with price, usual reply time and how long the chat stays open. A banner always reminds the patient that chat is **not for emergencies** and shows the country's emergency number.
2. The patient writes the first question (what's happening, since when, current medicines) and presses **Pay and start chat**, or **Start chat** if it's free.
3. Payment works as in 8.4. The chat opens **when the payment is confirmed**, and the doctor is notified instantly.
4. The doctor answers from **Urgent chat** in the staff menu. Messages appear live on both sides, and photos or PDFs can be attached; they are virus-scanned and visible only to the two people in the chat.
5. **Closing:** the doctor closes the chat with a written summary for the patient, or the patient presses **End chat**.
6. **No reply:** if the doctor doesn't reply before the chat ends, the patient is **refunded automatically**.
7. **Muting and blocking:** the doctor can mute a chat (messages still arrive, but silently) or block a patient from new chats. Blocking closes the open chat and refunds it.
8. Past chats and summaries stay under **My urgent consultations**.
9. **Video call:** while the chat is open, either side can press **Video call** (see 4.4d).

### 8.5a Points (loyalty discount)
If the clinic switched on **Points program** (staff menu), the patient earns points for every visit and for payments at the desk, and sees them under **My points**. When booking online, the patient ticks **Use my points** and the price drops immediately; at the desk the receptionist ticks the same box when taking payment, and the receipt shows the discount. Cancelling a booking or voiding a receipt gives the points back. The doctor chooses: points per visit, one point per amount paid, what a point is worth, the smallest number to use, the largest discount (up to 90%) and when points expire.

### 8.6 After the visit
- **Prescriptions:** finalized prescriptions appear in the portal and can be printed.
- **Follow-up:** if the doctor starts one, the patient answers short check-ins and can ask questions. Warning signs (e.g. «ضيق تنفس», chest pain) show emergency instructions immediately and alert the doctor.

---

## 9. Tests

Only Docker is needed:
```bash
docker compose -f docker-compose.test.yml run --rm backend-tests     # backend unit + integration tests (Testcontainers)
docker compose -f docker-compose.test.yml run --rm frontend-tests    # frontend type check, unit tests, production build
```
Both should end without failures: `BUILD SUCCESS` for the backend, and all tests passing with the build complete for the frontend. With local tools, use `cd backend/smart-clinic-api && mvn verify` and `cd frontend/web && npm ci && npm test`.

A list of what each test covers is in [documentation/features-and-tests.md](documentation/features-and-tests.md).

---

## 10. Troubleshooting

| Problem | Fix |
|---|---|
| `api` stays *unhealthy* | Run `docker compose logs api` and look at the last error. A missing or invalid value in `.env` is the usual cause; compare it with `.env.example` |
| Uploads say "virus scanner unavailable" | ClamAV is still downloading signatures (5–10 minutes after the first start), or there isn't enough RAM. Wait, or set `SCANNER_TYPE=none` for testing only |
| Gmail: `Authentication failed` | Use an **App Password**, not your normal password; 2-Step Verification must be on; `MAIL_FROM` must be the same Gmail address |
| Emails don't arrive | With the default settings they're not supposed to: look in Mailpit at http://localhost:8025. Otherwise check `docker compose logs api` for `mail` |
| AI says "unavailable" | Check `.env` (section 4.2) and **Admin → System**. For Ollama, did you run `ollama pull`? For OpenAI/Claude, are *Allow external AI providers* and the patient's *External AI providers* consent both on? |
| Payment stays "checking" with Paymob/Stripe | The gateway can't reach your webhook: use the ngrok/cloud address and register the webhook URL exactly as in 4.3 |
| Opening from another PC on the network doesn't work | In `.env`, set `WEB_BASE_URL=http://<server-ip>:3000` and add that address to `ALLOWED_ORIGINS`, then `docker compose up -d`. Or use ngrok |
| `ERR_CONNECTION_RESET` from the Windows host to a VM | Use `http://127.0.0.1:3000` instead of `localhost`, check the VirtualBox port forwarding, or use ngrok |
| Windows: "running scripts is disabled" | `powershell -ExecutionPolicy Bypass -File .\scripts\configure.ps1` |
| Logged out on every refresh (ngrok) | Always use the `https://` address |
| Build stops with network errors | Build one image at a time: `docker compose build api`, then `docker compose build web`, then `docker compose up -d` |

---

## 11. More documentation

| File | Contents |
|---|---|
| [`.env.example`](.env.example) | Every setting, with explanations |
| [documentation/features-and-tests.md](documentation/features-and-tests.md) | Full feature list, what each test covers, go-live checklist |
| [documentation/hosting-ngrok.md](documentation/hosting-ngrok.md) | ngrok details and troubleshooting |
| [documentation/hosting-oracle-free.md](documentation/hosting-oracle-free.md) | Free always-on cloud server with HTTPS |
| [documentation/deployment.md](documentation/deployment.md) | Production deployment |
| [documentation/clinical-charts.md](documentation/clinical-charts.md) | Dental, growth, vaccines, body diagram, referrals, lab trends, purchasing |
| [documentation/integrations.md](documentation/integrations.md) | API keys, webhooks, FHIR, single sign-on, emergency access, DICOM, insights |
| [documentation/security.md](documentation/security.md), [documentation/operations.md](documentation/operations.md) | Security model, backups, monitoring |
| `documentation/adr/` | Architecture decisions |

**Developing without Docker (hot reload):** this needs JDK 25, Maven 3.9+ and Node 24 (LTS).
1. Start only the infrastructure: `docker compose -f docker-compose.yml -f docker-compose.local-dev.yml up -d mongo mongo-init redis mailpit`.
2. Start the backend: `cd backend/smart-clinic-api && mvn spring-boot:run -Dspring-boot.run.profiles=dev` (API on port 8080).
3. Start the frontend: `cd frontend/web && npm install && npm run dev` (open http://localhost:5173).

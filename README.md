# Smart Clinic SaaS

A clinic platform for the MENA market, fully in Arabic and English. It serves independent doctors (with one clinic or several, e.g. Cairo **and** Alexandria) and medical groups. It covers patient records, appointments with online booking and payment, urgent paid chat, prescriptions with safety checks, AI assistance, follow-up after visits and subscriptions.

> **Demo/pilot use:** the default setup uses demo drug data, a demo AI and a test payment page. Don't enter real patient data until you've gone through the go-live checklist in [documentation/features-and-tests.md](documentation/features-and-tests.md).

**Contents**
1. [What you need](#1-what-you-need)
2. [Install the prerequisites, step by step](#2-install-the-prerequisites-step-by-step)
3. [Get the project and create the configuration file](#3-get-the-project-and-create-the-configuration-file)
4. [Run with Docker](#4-run-with-docker)
5. [Run with Kubernetes (K3s)](#5-run-with-kubernetes-k3s)
6. [Configuration reference: every section of .env](#6-configuration-reference-every-section-of-env)
7. [API testing with Postman](#7-api-testing-with-postman)
8. [First steps as a doctor (incl. several clinics)](#8-first-steps-as-a-doctor)
9. [Patient flow: online booking, online payment, urgent chat](#9-patient-flow-online-booking-online-payment-urgent-chat)
10. [Tests](#10-tests)
11. [Troubleshooting](#11-troubleshooting)
12. [More documentation](#12-more-documentation)

---

## 1. What you need

Everything runs in containers. You don't need to install Java, Maven, Node or MongoDB yourself.

| | Docker | Kubernetes (K3s) |
|---|---|---|
| RAM | 8 GB (16 GB with Ollama AI) | 8 GB free (7 GB works with `K8S_CLAMAV=false`) |
| Disk | 15 GB free | 30 GB free |
| OS | Windows 10/11 (64-bit) with WSL 2, or Ubuntu 22.04/24.04 | Ubuntu 22.04/24.04, on a server or inside WSL 2 |
| Internet | For the first build (downloads ~2 GB) | Same, plus the K3s installer |

The first build takes 10–25 minutes. Later starts take about a minute.

**Which one?** Docker is the simplest and is right for one computer or a demo. Kubernetes runs two or more copies of the API with a replicated database, for trying the production layout. Both read the same `.env`, and you can switch between them at any time (sections 4 and 5).

---

## 2. Install the prerequisites, step by step

### 2.1 Windows: WSL 2 with Ubuntu (needed for both Docker and Kubernetes)

1. Open **PowerShell as Administrator** (Start → type *PowerShell* → right-click → *Run as administrator*) and run:
   ```powershell
   wsl --install -d Ubuntu-24.04
   ```
   Restart the PC when asked. If WSL is already installed, run `wsl --update` instead.
2. Open **Ubuntu** from the Start menu. The first time, it asks for a Linux user name and password; remember the password (it's your `sudo` password).
3. Give WSL enough memory. In Windows, create `C:\Users\<you>\.wslconfig` with:
   ```
   [wsl2]
   memory=7GB
   ```
4. **For Kubernetes only:** turn on systemd inside Ubuntu (K3s runs as a system service):
   ```bash
   printf '[boot]\nsystemd=true\n' | sudo tee /etc/wsl.conf
   ```
5. In PowerShell run `wsl --shutdown`, then open Ubuntu again. Check: `systemctl is-system-running` should print `running` or `degraded`.

From here on, every command runs **in the Ubuntu window**: follow 2.2 exactly as on a Linux server.

> **Docker Desktop instead?** For the Docker setup only, you can install Docker Desktop for Windows (docker.com/products/docker-desktop, tick *Use WSL 2*) and run the same commands in PowerShell, using `.\scripts\configure.ps1` and `.\deploy\ngrok\tunnel.ps1`. Kubernetes needs Docker inside Ubuntu (2.2), so if you plan to try both, skip Docker Desktop.

### 2.2 Ubuntu (a server, a VM, or WSL)

1. **Basic tools** (`python3` runs the configuration check and the Postman generator):
   ```bash
   sudo apt-get update
   sudo apt-get install -y ca-certificates curl unzip openssl git python3
   ```
2. **Docker Engine and Docker Compose** (also needed for Kubernetes: it builds the app images):
   ```bash
   curl -fsSL https://get.docker.com | sudo sh
   sudo usermod -aG docker $USER
   newgrp docker                      # or log out and back in
   docker version && docker compose version
   ```
3. **Kubernetes:** nothing more to install by hand. `bash deploy/k8s/k8s.sh install` (section 5) installs K3s, which includes `kubectl`, the Traefik entry point and local storage. It asks for your `sudo` password once.
4. **Optional, for public HTTPS through ngrok:** a free account at **dashboard.ngrok.com**. Note your **Authtoken** (Getting Started → Your Authtoken) and your free static **domain** (Domains, e.g. `customary-cocoa-enclosure.ngrok-free.dev`). Don't install or run ngrok yourself; the project runs it in a container.
5. **Optional, for testing the API:** the Postman desktop app (postman.com/downloads), see section 7.

> **VirtualBox VM:** for the Docker setup, forward host 3000 → guest 3000 and 8025 → 8025 (*Settings → Network → Adapter 1 (NAT) → Port Forwarding*), or use ngrok, which works from any device.

---

## 3. Get the project and create the configuration file

1. **Unzip** the project and open its folder:
   ```bash
   unzip smart-clinic-saas.zip && cd smart-clinic-saas
   ```
2. **Create `.env`**, the single configuration file:
   ```bash
   bash scripts/configure.sh
   ```
   It copies the fully commented template [`.env.example`](.env.example) to `.env` and fills in random secret keys. Running it again is safe: it only fills in what's missing and never changes values you set. When you update to a newer version, run it again so new settings are added.
3. **Change what you need** (every setting is explained in section 6; the defaults work as they are):
   ```bash
   nano .env
   ```
4. **Check it:**
   ```bash
   python3 scripts/check-config.py
   ```
   It reports misspelled names (a misspelled setting silently does nothing), `true`/`false` settings with other values, and paid services switched on without their keys. It never prints secret values.

> **`.env` is the only file you edit.** Docker (local, ngrok and cloud) and Kubernetes all read it; nothing else needs changing. It contains your secret keys, so it's excluded from git and from the project ZIP. **Keep a backup copy** (password manager or USB): if `FIELD_ENCRYPTION_KEY` is lost, encrypted patient fields can't be read again.

---

## 4. Run with Docker

### 4.1 On this computer

```bash
docker compose up -d --build
docker compose ps                  # wait until "api" shows (healthy), 1–3 minutes
```

| What | Address |
|---|---|
| The app | http://localhost:3000 |
| Emails sent by the app (Mailpit) | http://localhost:8025 |
| API documentation (OpenAPI) | http://localhost:8080/api/v1/docs |
| The API itself (for Postman) | http://localhost:8080 |

To use it from another PC on your network, set `WEB_BASE_URL=http://<this-pc-ip>:3000`, add that address to `ALLOWED_ORIGINS`, then `docker compose up -d`.

### 4.2 With a public HTTPS address (ngrok)

ngrok gives the app a fixed public `https://` address, so phones, other computers and payment gateways can reach it, with no router changes. The public copy runs as a separate stack with its **own empty database**, so local test data stays private.

```bash
bash deploy/ngrok/tunnel.sh setup     # once: asks for the ngrok token, domain and admin email; saves them in .env
bash deploy/ngrok/tunnel.sh up        # stops the local stack, builds and starts the public one, prints the address
```

Open `https://<your-domain>`. The first visit shows an ngrok notice page: click **Visit Site**. Other commands: `url`, `status`, `logs api`, `backup`, `down`.

The address works only while the computer is on (VirtualBox: *Start → Headless Start*; turn off sleep in Windows). A free always-on cloud server with automatic HTTPS: [documentation/hosting-oracle-free.md](documentation/hosting-oracle-free.md).

### 4.3 Everyday commands

| Task | Local | ngrok |
|---|---|---|
| Start, or rebuild after an update | `docker compose up -d --build` | `bash deploy/ngrok/tunnel.sh up` |
| Apply `.env` changes | `docker compose up -d` | `bash deploy/ngrok/tunnel.sh up` |
| Status | `docker compose ps` | `bash deploy/ngrok/tunnel.sh status` |
| Follow the API log | `docker compose logs -f api` | `bash deploy/ngrok/tunnel.sh logs api` |
| Stop (data is kept) | `docker compose down` | `bash deploy/ngrok/tunnel.sh down` |
| Stop and **delete all data** | `docker compose down -v` | — |

**Update to a new version:** keep your `.env`, unzip the new version over the folder (or into a new folder and copy `.env` in), run `bash scripts/configure.sh` (adds new settings), then start again with `--build`. Data lives in Docker volumes and survives updates.

**Only one setup at a time** may use the ngrok domain: before starting Kubernetes, run `bash deploy/ngrok/tunnel.sh down`.

---

## 5. Run with Kubernetes (K3s)

The same app on Kubernetes: two or more API copies, a MongoDB replica set with sign-in, RabbitMQ for live updates between copies, SeaweedFS for files, Valkey, ClamAV and a daily backup. All open source. It reads the same `.env`.

1. **Stop Docker** if it's running (it frees memory and the ngrok address; its data is kept):
   ```bash
   bash deploy/ngrok/tunnel.sh down      # or: docker compose down
   ```
2. **Install K3s** (once):
   ```bash
   bash deploy/k8s/k8s.sh install
   ```
   If K3s is installed but stopped (for example after a reboot), the same command starts it.
3. **Optional settings** in `.env` (section 6.20): on a 7–8 GB machine set `K8S_CLAMAV=false`. With `APP_DOMAIN` and `NGROK_AUTHTOKEN` set, the cluster uses your ngrok address.
4. **Build and start everything** (first time 15–25 minutes):
   ```bash
   bash deploy/k8s/k8s.sh deploy
   bash deploy/k8s/k8s.sh status          # every pod should become Running, READY 1/1
   ```
5. **Open the app:** `bash deploy/k8s/k8s.sh url` prints the address: `https://<your ngrok domain>`, or `http://localhost` on the machine itself. Emails: `bash deploy/k8s/k8s.sh mail`, then http://localhost:8025.
6. **Optional, bring over your Docker data** (the Docker copy isn't changed):
   ```bash
   bash deploy/ngrok/tunnel.sh up && bash deploy/k8s/k8s.sh migrate && bash deploy/ngrok/tunnel.sh down
   ```

**Everyday commands**

| Task | Command |
|---|---|
| After changing code, or after an update | `bash deploy/k8s/k8s.sh deploy` |
| After changing only `.env` (faster) | `bash deploy/k8s/k8s.sh deploy --no-build` |
| What's running | `bash deploy/k8s/k8s.sh status` |
| Logs of all API copies (also `web`, `mongo`, `rabbitmq`, `clamav`, `ngrok`…) | `bash deploy/k8s/k8s.sh logs api` |
| Number of API copies | `bash deploy/k8s/k8s.sh scale 3` |
| Chat stuck on "Reconnecting…" ("Broker not available") | `bash deploy/k8s/k8s.sh realtime` |
| Backup now | `bash deploy/k8s/k8s.sh backup` |
| Stop the cluster to free memory / start it again (data kept) | `bash deploy/k8s/k8s.sh stop` / `start` |
| Back to Docker | `bash deploy/k8s/k8s.sh stop`, then `bash deploy/ngrok/tunnel.sh up` |
| Remove K3s and **all cluster data** (asks first) | `bash deploy/k8s/k8s.sh uninstall` |

**If the page loads but every request fails with 502:** run `bash deploy/ngrok/tunnel.sh down` (the Docker ngrok is still answering on the same domain), then check `kubectl -n smart-clinic get pods` and `bash deploy/k8s/k8s.sh logs api`. Pods stuck in `Pending` mean not enough memory: set `K8S_CLAMAV=false` and deploy again.

Real servers with your own domain and Let's Encrypt HTTPS, Argo CD and more: [deploy/k8s/README.md](deploy/k8s/README.md).

---

## 6. Configuration reference: every section of .env

Every setting lives in `.env`, in the same order as the sections below; `.env.example` explains each line again. After a change:
- **Docker:** `docker compose up -d` (ngrok: `bash deploy/ngrok/tunnel.sh up`). Only containers whose settings changed restart.
- **Kubernetes:** `bash deploy/k8s/k8s.sh deploy --no-build`.

An empty value means "use the default". Durations use ISO-8601: `PT15M` = 15 minutes, `PT2H` = 2 hours, `P14D` = 14 days. Run `python3 scripts/check-config.py` after editing.

### 6.1 Address of the app

| Setting | Default | How to set it |
|---|---|---|
| `WEB_BASE_URL` | `http://localhost:3000` | The address people open. Links in emails and payment pages point here. With ngrok, cloud or Kubernetes it's set from `APP_DOMAIN` automatically |
| `ALLOWED_ORIGINS` | `http://localhost:3000,http://localhost:5173` | Comma-separated addresses allowed to call the API from a browser. Add `http://<pc-ip>:3000` to use it from another PC |
| `APP_DOMAIN` | — | Your public domain **without** `https://`, e.g. `customary-cocoa-enclosure.ngrok-free.dev`. Used by ngrok, the cloud setup and Kubernetes |
| `NGROK_AUTHTOKEN` | — | From dashboard.ngrok.com → Your Authtoken. Keep it private; if it was ever shared, reset it there and paste the new one |

### 6.2 Side menu: hide pages you don't use

`HIDDEN_PAGES` takes a comma-separated list of page names, e.g. `HIDDEN_PAGES=lab,inventory,insurance,settings/loyalty`.

- Hidden pages disappear from the staff side menu for everyone, and opening their address shows "This page is turned off".
- The home page and `security` can't be hidden. Hiding `settings` hides only the main Settings page, not `settings/billing` and the other settings pages.
- Hiding is not a permission: what each person may do is still decided by their roles (Staff → Roles & permissions).
- A page shows up only when it isn't hidden **and** the person's role allows it **and** its feature is on (for example `intelligence`, `knowledge`, `support` and `settings/integrations` also need their feature flag in Admin → Features).

Page names: `appointments` `reception` `tasks` `chat` `follow-ups` `patients` `lab` `inventory` `insurance` `doctors` `staff` `cash` `invoices` `services` `payments` `reports` `ai/history` `intelligence` `knowledge` `emergency-access` `profile/doctor` `settings/clinic-page` `settings/loyalty` `settings/intake` `settings/vaccines` `automations` `reviews` `settings/website` `settings/integrations` `settings/sso` `settings/invoicing` `import` `voice` `settings/clinics` `settings/templates` `settings/billing` `audit` `settings` `support`.

`check-config.py` warns about names that aren't pages.

### 6.3 Accounts and sign-in

| Setting | Default | How to set it |
|---|---|---|
| `PLATFORM_ADMIN_EMAILS` | `admin@smartclinic.local` | Comma-separated emails of platform super-admins. Sign up with one of them to get the `/admin` console |
| `PLATFORM_ADMIN_REQUIRE_MFA` | `true` | Super-admins must use an authenticator app. Keep `true` on any public address |
| `REQUIRE_EMAIL_VERIFICATION` | `false` | New accounts must click a link in an email first. Turn on once real email works (6.6) |

### 6.4 Protecting sign-in and sign-up

**IP blocking** is on by default. When one public IP makes `AUTH_MAX_ATTEMPTS` (10) failed sign-ins or sign-ups within `AUTH_ATTEMPT_WINDOW` (`PT15M`), it is blocked for `AUTH_BLOCK_DURATION` (`PT1H`).
- Successful sign-ins don't count, so a whole clinic on one connection is fine. Private addresses (192.168.x.x, 10.x.x.x) are never blocked.
- Put your clinic's own internet IP in `AUTH_IP_ALLOWLIST`. Unblock early in **/admin → Blocked IPs**. `AUTH_PROTECTION_ENABLED=false` turns it off.

**reCAPTCHA** ("I'm not a robot" on sign-in and sign-up):
1. Open https://www.google.com/recaptcha/admin/create and choose **Challenge (v2) → "I'm not a robot" Checkbox**.
2. Under **Domains**, add your `APP_DOMAIN` and `localhost`.
3. Set `RECAPTCHA_ENABLED=true`, `RECAPTCHA_SITE_KEY=…` and `RECAPTCHA_SECRET_KEY=…`. The secret key never leaves the server.

The general limit `RATE_LIMIT_AUTH_PER_MINUTE` (6.15) and the per-account lock after repeated wrong passwords always apply.

### 6.5 Secrets

`JWT_SECRET`, `FIELD_ENCRYPTION_KEY`, `IDENTITY_HMAC_KEY` and `PAYMENT_SANDBOX_SECRET` are filled in by `scripts/configure.sh`. Don't type them yourself.
- The local Docker setup uses built-in development keys; ngrok, cloud and Kubernetes use these.
- **Never change `FIELD_ENCRYPTION_KEY` once there is data**: encrypted fields would become unreadable. Back these values up.
- Kubernetes adds its own generated passwords (`K8S_MONGO_*`, `K8S_VALKEY_PASSWORD`, `K8S_RABBITMQ_PASSWORD`, `K8S_S3_*`) on the first deploy. Keep them too.

### 6.6 Email

- **Default (Mailpit):** nothing is delivered. Every email appears at http://localhost:8025 (Kubernetes: `k8s.sh mail`). Ideal for testing.
- **Print emails to the API log** instead: `MAIL_TRANSPORT=log`.
- **Real emails with Gmail:**
  1. Turn on **2-Step Verification** for the Google account (myaccount.google.com → Security).
  2. Create an **App Password** at myaccount.google.com/apppasswords, named *Smart Clinic*, and copy the 16 letters.
  3. Replace the email block in `.env` with:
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
     `MAIL_FROM` must be the same Gmail address. The password is the App Password without spaces.
  4. Gmail allows about 500 emails a day. Brevo, Mailgun, Outlook and other SMTP providers work the same way.

### 6.7 AI assistant

The app tries **your own model (Ollama)**, then an **external provider (OpenAI or Claude)**, then the **demo rules**. An external provider is used only when the organization allowed it (**Settings → Allow external AI providers**) **and** the patient consented. Names and identifiers are removed before anything is sent, and doctors must accept every suggestion.

| Option | Settings |
|---|---|
| Demo (default, rule-based, labelled "demo") | `AI_DEMO_ENABLED=true` |
| Ollama in Docker (free, private, ~8 GB extra RAM) | `COMPOSE_PROFILES=ollama`, `AI_INTERNAL_ENABLED=true`, `AI_INTERNAL_MODEL=llama3.1:8b`. Then once: `docker compose exec ollama ollama pull llama3.1:8b`. Kubernetes runs Ollama by itself when `AI_INTERNAL_ENABLED=true` |
| Ollama installed on your PC | Same, but `AI_INTERNAL_BASE_URL=http://host.docker.internal:11434` and no `ollama` profile |
| OpenAI | `AI_EXTERNAL_ENABLED=true`, `AI_EXTERNAL_PROVIDER=openai`, `AI_EXTERNAL_API_KEY=sk-…` (platform.openai.com → API keys). Optional `AI_EXTERNAL_MODEL` |
| Claude | `AI_EXTERNAL_ENABLED=true`, `AI_EXTERNAL_PROVIDER=anthropic`, `AI_EXTERNAL_API_KEY=sk-ant-…` (console.anthropic.com). Optional `AI_EXTERNAL_MODEL` |

`AI_INTERNAL_API_KEY` is only needed for an Ollama-compatible server that requires a key. `AI_EXTERNAL_BASE_URL` is for an OpenAI-compatible gateway. `AI_TIMEOUT` (`PT60S`) and `AI_REQUESTS_PER_HOUR` (60 per user) are limits. Once a real model works, set `AI_DEMO_ENABLED=false`. **Admin → System** shows the active provider.

### 6.8 Online payments

- **Sandbox (default):** `PAYMENT_SANDBOX_ENABLED=true` gives a built-in test checkout page with *Pay (test)* and *Simulate a declined card*. No real money. Set it to `false` once a real gateway works.
- `PAYMENT_CHECKOUT_EXPIRY` (`PT15M`) is how long a slot stays held while the patient pays.
- **Paymob (Egypt, EGP):**
  1. Set `PAYMOB_ENABLED=true` with `PAYMOB_SECRET_KEY`, `PAYMOB_PUBLIC_KEY`, `PAYMOB_HMAC_SECRET` and `PAYMOB_INTEGRATION_IDS` (comma-separated) from the Paymob dashboard.
  2. Set the transaction callback to `https://<APP_DOMAIN>/api/v1/payments/webhooks/paymob`.
- **Stripe:**
  1. Set `STRIPE_ENABLED=true`, `STRIPE_SECRET_KEY` and `STRIPE_WEBHOOK_SECRET`.
  2. Add the webhook `https://<APP_DOMAIN>/api/v1/payments/webhooks/stripe` with the events `checkout.session.completed`, `checkout.session.async_payment_succeeded`, `checkout.session.async_payment_failed` and `checkout.session.expired`.
- Real gateways need the public address (ngrok, cloud or Kubernetes) to reach the webhook.

### 6.9 Notifications

| Setting | Default | Meaning |
|---|---|---|
| `REMINDER_HOURS_BEFORE` | `24` | Appointment reminder this many hours before the visit (in the app and by email) |
| `NOTIFY_EMAIL_ENABLED` | `true` | Master switch for notification emails. Account emails (verification, password reset, invitations) are always sent |
| `NOTIFY_DEFAULT_EMAIL_CATEGORIES` | (all but ACCOUNT) | Emailed to people who haven't chosen their own: any of `APPOINTMENTS,CLINICAL,ACCOUNT,BILLING,CHAT,FOLLOWUP` |
| `NOTIFY_RETENTION_DAYS` | `90` | In-app notifications older than this are deleted |

### 6.10 WhatsApp

**Without any setup,** the green WhatsApp button on each appointment opens WhatsApp with a ready reminder; staff just press *Send*.

**Automatic messages** (confirmation and reminder) use Meta's WhatsApp Business Cloud API:
1. Create a Meta Business account at business.facebook.com and add the clinic's number in **WhatsApp Manager**.
2. At developers.facebook.com → your app → **WhatsApp → API Setup**, copy the **Phone number ID** and create a permanent access token (System user → Generate token → `whatsapp_business_messaging`).
3. In **Message templates**, create the *Utility* templates `appointment_confirmation` and `appointment_reminder`, each with `{{1}}` patient, `{{2}}` doctor, `{{3}}` clinic, `{{4}}` date and time. Optionally also create `clinic_message` (`{{1}}` clinic, `{{2}}` text) and `followup_checkin` (`{{1}}` first name, `{{2}}` doctor, with three quick-reply buttons). Wait for approval.
4. Set `WHATSAPP_ENABLED=true`, `WHATSAPP_PHONE_NUMBER_ID` and `WHATSAPP_ACCESS_TOKEN`. Change `WHATSAPP_*_TEMPLATE` and `WHATSAPP_LANGUAGE_AR/EN` only if your template names or language codes differ. `WHATSAPP_API_VERSION` is normally left as it is.
5. **For button answers:** in your Meta app → WhatsApp → Configuration, set the callback `https://<APP_DOMAIN>/api/v1/public/whatsapp/webhook` and any long random verify token. Put that token in `WHATSAPP_WEBHOOK_VERIFY_TOKEN`, and the app secret (App settings → Basic) in `WHATSAPP_APP_SECRET`.
6. In the app, turn it on in **Clinic web page → WhatsApp confirmations and reminders**.

Messages go only to patients who agreed. To test without Meta, set `WHATSAPP_PROVIDER=log` (messages are written to the API log).

### 6.11 SMS (paid)

`SMS_ENABLED=true` turns SMS on.
- With `SMS_PROVIDER=log`, messages are written to the API log (for testing).
- With `SMS_PROVIDER=http`, each message is sent as `POST SMS_URL` with JSON `{to, text, sender}` and `Authorization: Bearer SMS_TOKEN`. `SMS_SENDER` is the sender name your gateway approved.

Only patients who agreed to communications get SMS.

### 6.12 Egyptian Tax Authority e-receipts (paid registration)

- `ETA_ENABLED=true` turns e-receipts on; each clinic also switches them on in **Settings → Billing**.
- `ETA_PROVIDER` is `log` (testing) or `api`.
- `ETA_ENVIRONMENT` is `preprod` (the ETA test system; try there first) or `production`.

### 6.13 Growth charts

`GROWTH_TABLES_DIR` is a folder inside the API container holding the six official WHO tables (see [documentation/clinical-charts.md](documentation/clinical-charts.md)). Leave it empty to use the built-in approximation; the screen then says the percentiles are approximate.

### 6.14 DICOM image viewer, and testing switches

- **DICOM viewer:**
  - `DICOM_ENABLED=true` stores uploaded `.dcm` files in Orthanc and opens them in the OHIF or Stone viewer.
  - With Docker, also add `dicom` to `COMPOSE_PROFILES`; Kubernetes adds it by itself.
  - `DICOM_ORTHANC_URL`, `DICOM_ORTHANC_USERNAME` and `DICOM_ORTHANC_PASSWORD` are only for an Orthanc you run elsewhere.
- **Testing switches. Keep them `false` on a real server:**
  - `SSO_ALLOW_HTTP=true` allows an `http://` identity provider, such as the local Keycloak started with `COMPOSE_PROFILES=sso`, whose admin password is `KEYCLOAK_ADMIN_PASSWORD`.
  - `WEBHOOKS_ALLOW_PRIVATE=true` allows webhooks to private addresses.

### 6.15 Documents, drugs and limits

| Setting | Default | Meaning |
|---|---|---|
| `SCANNER_TYPE` | `clamav` | Virus-scan uploads (~2 GB RAM). `none` skips scanning: development only |
| `MAX_UPLOAD_SIZE` | `50MB` | Largest file people can upload |
| `OCR_LANGUAGES` | `ara+eng` | Languages used to read scanned documents |
| `MEDICATIONS_SEED_DEMO` | `true` | Loads a small demo drug list. **Not for real patients**: import a licensed drug database |
| `RATE_LIMIT_AUTH_PER_MINUTE` | `30` | Sign-in and registration attempts per minute per IP |

Plans and prices for subscriptions are in `backend/smart-clinic-api/src/main/resources/billing/plans.json` (placeholders: set your own before charging anyone).

### 6.16 Daily backup

- **Docker:** the `backup` container saves the database and uploaded files every day into `BACKUP_DIR` (`./backups`), at `BACKUP_HOUR` (UTC; Cairo is UTC+2), and keeps `BACKUP_KEEP_DAYS` days (14).
- **Kubernetes:** backups go to `backups/k8s/`; `k8s.sh backup` runs one now.

Copy the folder off the computer regularly. To restore a Docker database copy (this **replaces** the current data):
```bash
docker compose cp backups/db-<date>.archive.gz mongo:/tmp/db.gz
docker compose exec mongo mongorestore --drop --gzip --archive=/tmp/db.gz
```
The organization owner can also download all the organization's data at any time: **Settings → Download all data**.

### 6.17 Voice assistant

Doctors set working hours, vacations, prices and invite assistants by speaking Arabic or English. Typing the same sentences always works.
- `VOICE_ENABLED=true` turns on speech-to-text (Whisper, MIT licence, runs on your machine). With Docker, also add `voice` to `COMPOSE_PROFILES`; Kubernetes adds it by itself.
- `VOICE_MODEL` is `tiny`, `base`, `small` (default, ~1 GB RAM, good Arabic) or `medium` (~3 GB, better).
- `VOICE_MEMORY_LIMIT` (`2g`) and `VOICE_CPUS` (`1`) cap what it may use. `VOICE_STT_URL` normally stays as it is.

### 6.18 Video calls in urgent chat

Video goes directly between the two browsers (WebRTC, encrypted, never recorded). It works on `https://` addresses and on `localhost`.
- `CALL_STUN_URLS` helps the browsers find each other.
- If calls fail on some mobile networks, run the open-source coturn relay:
  1. Add `turn` to `COMPOSE_PROFILES`.
  2. Open UDP/TCP 3478 and UDP 49160–49200.
  3. Set `CALL_TURN_URLS=turn:<public IP>:3478` and a long random `CALL_TURN_SECRET`.
- `CALL_TURN_TTL` is how long relay credentials stay valid.

### 6.19 Monitoring and crash reports

- **Monitoring:** `MONITORING_ENABLED=true` publishes metrics on `127.0.0.1:METRICS_PORT` for Prometheus and ships JSON logs to OpenSearch through Fluent Bit. Set `OPENSEARCH_HOST`, `OPENSEARCH_PORT`, `OPENSEARCH_TLS`, `OPENSEARCH_USER` and `OPENSEARCH_PASSWORD` to your OpenSearch. See [deploy/monitoring/README.md](deploy/monitoring/README.md).
- **Crash reports:** `ERROR_TRACKING_DSN` is the DSN of GlitchTip or any Sentry-compatible server (empty = off). Data is scrubbed of personal details first. `ERROR_TRACKING_ENVIRONMENT` labels the reports. On Kubernetes, `K8S_OPS=true` runs GlitchTip for you.

### 6.20 Kubernetes

| Setting | Default | Meaning |
|---|---|---|
| `K8S_MODE` | `wsl` | `wsl` = one test machine. `server` = real servers with `APP_DOMAIN` and free Let's Encrypt HTTPS |
| `K8S_CLAMAV` | `true` | `false` leaves out the virus scanner (~2 GB less memory; testing only) |
| `K8S_OPS` | `false` | `true` adds GlitchTip (crash reports) and Uptime Kuma (status page), ~1 GB |
| `K8S_REGISTRY` | — | Server mode with several machines: where images are pushed |

Which optional parts run is taken from the switches above: voice, Ollama (`AI_INTERNAL_ENABLED`), DICOM, ngrok (`NGROK_AUTHTOKEN`) and ops. Every other line of `.env` is passed to the app unchanged; empty values fall back to the defaults, exactly as with Docker.

### 6.21 Optional Docker services

`COMPOSE_PROFILES` is a comma-separated list for Docker only, e.g. `COMPOSE_PROFILES=voice,turn`:
- `ollama`: the Ollama AI server (6.7)
- `voice`: speech-to-text (6.17)
- `turn`: the video-call relay (6.18)
- `dicom`: Orthanc and the image viewers (6.14)
- `sso`: a local Keycloak for trying single sign-on (6.14)

### 6.22 Advanced tuning

These rarely change, so they're commented out at the end of `.env.example`. Remove the `#` to change one.

| Setting | Default | Meaning |
|---|---|---|
| `ACCESS_TOKEN_TTL` / `REFRESH_TOKEN_TTL` | `PT15M` / `P14D` | Sign-in token life / how long "stay signed in" lasts |
| `AUDIT_SEAL_INTERVAL` | `PT30S` | How often the tamper-evident audit log is sealed |
| `CURRENT_MEDICATION_DAYS` | `30` | A prescription counts as current medication for this many days |
| `EXTRACTION_ENABLED`, `OCR_MAX_PAGES`, `OCR_TIMEOUT` | `true`, `20`, `PT2M` | Reading text out of uploaded documents |
| `CLAMAV_TIMEOUT` | `PT60S` | Virus-scan time limit |
| `MAX_UPLOAD_REQUEST_SIZE` | `55MB` | Keep a little above `MAX_UPLOAD_SIZE` |
| `RATE_LIMIT_WEBHOOK_PER_MINUTE` | `300` | Payment/WhatsApp webhook calls per minute per IP |
| `JOBS_WORKER_ENABLED`, `JOBS_POLL_INTERVAL` | `true`, `PT2S` | Background jobs (emails, reminders, webhooks) |
| `APP_RELEASE` | — | Version label in crash reports |

Container wiring (database and cache addresses, storage, message broker) is set by `docker-compose.yml` and the Kubernetes files, not by you.

---

## 7. API testing with Postman

The folder `postman/` holds a collection with **every API endpoint (455 requests, grouped by area)** and two environments:

| File | Use |
|---|---|
| `Smart-Clinic-API.postman_collection.json` | All requests, with example bodies and descriptions |
| `Smart-Clinic-Local.postman_environment.json` | `baseUrl` = `http://localhost:8080` (Docker on this machine) |
| `Smart-Clinic-Public.postman_environment.json` | `baseUrl` = `https://YOUR-APP-DOMAIN`: change it to your ngrok/cloud/Kubernetes address |

1. In Postman: **Import** → drop the three files. Select an environment at the top right.
2. In the environment, set `email` and `password` to an existing account, or run **Auth & account → Register** first with those values.
3. Run **Auth & account → Login**. The access token is saved into `accessToken` and sent with every request. If the account uses two-step verification, run **Verify** with your 6-digit code next.
4. Run **Organizations & clinics → Workspaces**. Your organization and clinic are saved (`organizationId`, `clinicId`) and sent as `X-Organization-Id` / `X-Clinic-Id`, the way the web app does.
5. Use any request. Creating a patient or an appointment saves `patientId` / `appointmentId` for the next requests; other ids go into the request's path variables.

**Things to know:**
- **Expired sign-in:** the access token lasts 15 minutes; run Login again when requests return `401`.
- **Response shape:** every response is `{success, data, error: {code, message}, meta: {requestId}}`.
- **Integration API (API key):** requests in this folder use `X-Api-Key: {{apiKey}}`. Create a key in **Settings → Integrations** and paste it into `apiKey`.
- **Admin:** requests under *Platform admin & support* need a super-admin account (`PLATFORM_ADMIN_EMAILS`).
- **Regenerate after code changes:** the collection is generated from the source code, so it never goes stale. Run `python3 scripts/postman/generate.py` after adding or changing endpoints.

---

## 8. First steps as a doctor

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

### 8.1 What's on each page

- **Today (dashboard):** today's appointments, the waiting room with how long each patient has waited and a *Start visit* button, today's income, new patients this month, follow-up alerts, and charts of the last 14 days.
- **Appointments:** switch between *Day* and *Week*. In the week view, click an empty hour to book, or an appointment to check in, start the visit, reschedule or open the patient.
- **Search:** the box in the top bar finds a patient from any page (press Ctrl+K).
- **Patient → Patient 360:** allergies, conditions, current medicines and last vital signs, with everything else in one dated list you can filter.
- **Visit → AI scribe:** tick that the patient agreed, press *Start recording*, talk normally, press *Finish*, then *Draft the note*. Add each part you agree with to the visit. Needs AI switched on (Settings) and the patient's AI consent; speech needs the `voice` service (6.17). You can also type or paste notes.
- **Prescription → Saved sets:** *Save as set* keeps the current medicines; one click adds a set to the next prescription.
- **Lab & imaging:** everything waiting for a result. *Enter result* → pick a panel (CBC, diabetes, lipids…) → type values; high/low are marked automatically.
- **Stock:** add items, *Receive* deliveries with batch and expiry, *Give out* (earliest expiry first), correct after counting, see the stock card. Cards at the top show low, expiring and expired stock.
- **Insurance:** add companies (usual share %), add each patient's insurance on their page (member number, plan, dates), create a claim there, then follow it: submitted → approved / partly / rejected → paid.

### 8.2 More features

- **Billing:** service catalog and price lists, patient invoices with balances and instalments, printable A4 invoices, ETA e-receipts (off until you register — `ETA_ENABLED`).
- **Reception:** queue numbers, TV board and QR self check-in, online intake forms, family/guardian accounts, CSV/Excel import, patient merge and tags.
- **Growth:** automations (reminders, recalls, tasks) and staff tasks, SMS (off until you choose a gateway), surveys and public reviews, clinic website with your own domain and an assistant, WhatsApp check-in buttons.
- **Clinical:** dental chart, growth percentiles, vaccinations, body diagram, referral letters, lab trends and critical-result alerts, suppliers / purchase orders / transfers between branches, AI history, patient header card and diagnosis timeline — see [documentation/clinical-charts.md](documentation/clinical-charts.md) (install the official WHO growth tables and check the example vaccine schedule and critical limits before clinical use).
- **Integrations and platform:** API keys, webhooks, FHIR R4, single sign-on (OpenID Connect / Keycloak), emergency (break-glass) access, DICOM viewer (Orthanc + OHIF), clinic insights, knowledge base, help tickets, feature flags — see [documentation/integrations.md](documentation/integrations.md).

---

## 9. Patient flow: online booking, online payment, urgent chat

### 9.1 Create the account and connect to the clinic (once per clinic)
1. The patient opens the app, chooses **Create an account** and picks **A patient**, then signs in.
2. On **My health profile** they fill in name, mobile, date of birth and so on, then press **Save changes**.
3. At the clinic's reception, the patient presses **Show my code** under *Connect to a clinic*. It's an 8-character code, valid for 15 minutes and usable once.
4. The receptionist or doctor opens **Patients → Connect with code** and types the code. The patient's profile is now linked to that clinic, and the clinic appears under **My clinics** in the patient's portal.
5. If the doctor also works in Alexandria, the patient repeats steps 3–4 there. Each clinic only sees what it records itself.

### 9.2 Find a clinic and book (no code needed)
1. In the patient portal, press **Find a clinic** (the banner at the top of *My health profile*).
2. Filter by **city**, **area**, **specialty** or clinic name. Optionally switch on *Only clinics that take online bookings*.
3. Each clinic card shows the address, specialty and starting price. When the doctor gives an online discount, it shows **"10% off online"** with the regular price struck through.
4. Press **Book an appointment**, then choose the doctor and a free time. The dialog shows the fee, the online price and the saving (e.g. "Save 10% (30 EGP) by booking online").
5. Press **Clinic page** on a card to see the clinic's full page (doctors' photos and profiles, hours, map, WhatsApp). Patients can also open a clinic's page directly from a link or QR code the clinic shares.
6. The first time at a clinic, the patient ticks **"I agree to share my profile with … "**. This connects their profile to that clinic, exactly like showing a code at reception, and the consent is recorded.
   They can also tick **Send me booking confirmations and reminders on WhatsApp**.
7. Payment and confirmation then work as in 9.4. The clinic appears under **My clinics** from now on. The discounted price is saved on the appointment, so reception charges the same amount at the clinic.

### 9.3 Book from "My clinics"
1. Under **My clinics**, the patient presses **Book appointment** next to the clinic.
2. They choose the **doctor**, then a **day**, then one of the free **times**. Only times inside the doctor's working hours are shown, minus already-booked times and the minimum notice. Optionally they add the reason for the visit.
3. The dialog shows the **consultation fee** and either *pay at the clinic* or *pay online to confirm*.
4. **No online payment required:** the patient presses **Book**. The appointment is confirmed immediately, the patient gets a notification and email, and the doctor is notified of the online booking.
5. **Online payment required:** see 9.4.
6. A reminder arrives `REMINDER_HOURS_BEFORE` hours before the visit. The patient can cancel from **My upcoming appointments**. If they cancel before the doctor's refund cut-off, the payment is refunded automatically; if the clinic cancels, it's always refunded.
7. At the clinic, staff press **Check in** and then **Start visit**.

### 9.4 Pay online
1. The patient presses **Pay and book**. The time is **held** for `PAYMENT_CHECKOUT_EXPIRY` (15 minutes), so nobody else can take it.
2. The patient is taken to the checkout:
   - **Sandbox:** a test page. **Pay (test)** succeeds; **Simulate a declined card** fails.
   - **Paymob or Stripe:** the real card or wallet page.
3. After paying, the patient returns to *Payment received*. The appointment is confirmed **only when the gateway's signed webhook arrives**, never by the browser redirect alone. If the page says it's still checking, the patient can close it; the appointment updates by itself.
4. **Not paid in time, or declined:** the hold is released and the patient can book again. If they closed the page, **Pay now** appears next to the appointment while the hold lasts.
5. Receipts are listed under **My payments**. The clinic sees all payments under **Payments** and can issue full or partial refunds.

### 9.5 Urgent chat (paid or free)
1. Under **My clinics**, the patient presses **Urgent chat**. The list shows the doctors who offer it, with price, usual reply time and how long the chat stays open. A banner always reminds the patient that chat is **not for emergencies** and shows the country's emergency number.
2. The patient writes the first question (what's happening, since when, current medicines) and presses **Pay and start chat**, or **Start chat** if it's free.
3. Payment works as in 9.4. The chat opens **when the payment is confirmed**, and the doctor is notified instantly.
4. The doctor answers from **Urgent chat** in the staff menu. Messages appear live on both sides, and photos or PDFs can be attached; they are virus-scanned and visible only to the two people in the chat.
5. **Closing:** the doctor closes the chat with a written summary for the patient, or the patient presses **End chat**.
6. **No reply:** if the doctor doesn't reply before the chat ends, the patient is **refunded automatically**.
7. **Muting and blocking:** the doctor can mute a chat (messages still arrive, but silently) or block a patient from new chats. Blocking closes the open chat and refunds it.
8. Past chats and summaries stay under **My urgent consultations**.
9. **Video call:** while the chat is open, either side can press **Video call** (see 6.18).

### 9.5a Points (loyalty discount)
If the clinic switched on **Points program** (staff menu), the patient earns points for every visit and for payments at the desk, and sees them under **My points**. When booking online, the patient ticks **Use my points** and the price drops immediately; at the desk the receptionist ticks the same box when taking payment, and the receipt shows the discount. Cancelling a booking or voiding a receipt gives the points back. The doctor chooses: points per visit, one point per amount paid, what a point is worth, the smallest number to use, the largest discount (up to 90%) and when points expire.

### 9.6 After the visit
- **Prescriptions:** finalized prescriptions appear in the portal and can be printed.
- **Follow-up:** if the doctor starts one, the patient answers short check-ins and can ask questions. Warning signs (e.g. «ضيق تنفس», chest pain) show emergency instructions immediately and alert the doctor.

---

## 10. Tests

Only Docker is needed:
```bash
docker compose -f docker-compose.test.yml run --rm backend-tests     # backend unit + integration tests (Testcontainers)
docker compose -f docker-compose.test.yml run --rm frontend-tests    # frontend type check, unit tests, production build
```
Both should end without failures: `BUILD SUCCESS` for the backend, and all tests passing with the build complete for the frontend. With local tools, use `cd backend/smart-clinic-api && mvn verify` and `cd frontend/web && npm ci && npm test`.

A list of what each test covers is in [documentation/features-and-tests.md](documentation/features-and-tests.md).

---

## 11. Troubleshooting

| Problem | Fix |
|---|---|
| `api` stays *unhealthy* | Run `python3 scripts/check-config.py`, then `docker compose logs api` and look at the last error. A missing or invalid value in `.env` is the usual cause |
| A setting in `.env` seems to do nothing | `python3 scripts/check-config.py` finds misspelled names; then apply it (`docker compose up -d`, or `k8s.sh deploy --no-build`) |
| Chat stuck on "Reconnecting…"; hovering shows "Broker not available" (Kubernetes) | `bash deploy/k8s/k8s.sh realtime` resets the RabbitMQ user to the password in `.env` and checks the STOMP plugin; reload the page after a few seconds |
| Pages load but requests fail with 502 (Kubernetes) | `bash deploy/ngrok/tunnel.sh down` (Docker's ngrok still answers on the same domain), then `kubectl -n smart-clinic get pods` and `k8s.sh logs api` |
| Uploads say "virus scanner unavailable" | ClamAV is still downloading signatures (5–10 minutes after the first start), or there isn't enough RAM. Wait, or set `SCANNER_TYPE=none` for testing only |
| Gmail: `Authentication failed` | Use an **App Password**, not your normal password; 2-Step Verification must be on; `MAIL_FROM` must be the same Gmail address |
| Emails don't arrive | With the default settings they're not supposed to: look in Mailpit at http://localhost:8025. Otherwise check `docker compose logs api` for `mail` |
| AI says "unavailable" | Check `.env` (section 6.7) and **Admin → System**. For Ollama, did you run `ollama pull`? For OpenAI/Claude, are *Allow external AI providers* and the patient's *External AI providers* consent both on? |
| Payment stays "checking" with Paymob/Stripe | The gateway can't reach your webhook: use the ngrok/cloud address and register the webhook URL exactly as in 6.8 |
| Opening from another PC on the network doesn't work | In `.env`, set `WEB_BASE_URL=http://<server-ip>:3000` and add that address to `ALLOWED_ORIGINS`, then `docker compose up -d`. Or use ngrok |
| `ERR_CONNECTION_RESET` from the Windows host to a VM | Use `http://127.0.0.1:3000` instead of `localhost`, check the VirtualBox port forwarding, or use ngrok |
| Windows: "running scripts is disabled" | `powershell -ExecutionPolicy Bypass -File .\scripts\configure.ps1` |
| Logged out on every refresh (ngrok) | Always use the `https://` address |
| Build stops with network errors | Build one image at a time: `docker compose build api`, then `docker compose build web`, then `docker compose up -d` |

---

## 12. More documentation

| File | Contents |
|---|---|
| [`.env.example`](.env.example) | Every setting, with explanations (section 6 summarizes them) |
| [`postman/`](postman) | Postman collection and environments (section 7) |
| [deploy/k8s/README.md](deploy/k8s/README.md) | Kubernetes details: layout, security, real servers |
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

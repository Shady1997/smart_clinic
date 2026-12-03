# Hosting Smart Clinic for free on Oracle Cloud (Always Free VM)

This guide puts the **whole stack** on one free Oracle Cloud server with real HTTPS:

```
Internet ──443──► Caddy (automatic Let's Encrypt certificate)
                    ├── /api/*, /ws  ──► api   (Spring Boot, demo profile)
                    └── everything else ──► web (React app on nginx)
          internal only: mongo · redis · clamav · mailpit
```

> **Demo / pilot use only. Do not store real patient data on this setup.** It has no managed backups, no encrypted
> object storage, no licensed drug database, and sandbox payments only. For real clinics follow
> `documentation/deployment.md` (production profile and go-live checklist).

What you need: a credit/debit card for Oracle's identity check (you are **not** charged on Always Free), a PC with
SSH (Windows 10/11 has it built in: PowerShell → `ssh`), and the project zip.

Time: about 45 minutes. Most of it is waiting for the first build.

---

## Step 1: Create the Oracle Cloud account

1. Go to **oracle.com/cloud/free** → *Start for free*.
2. Choose your **Home Region** carefully. It cannot be changed later, and Always Free servers exist only there. Pick
   one near your users. Examples: *Saudi Arabia West (Jeddah)*, *UAE East (Dubai)*, *Germany Central (Frankfurt)*.
3. Finish the card verification. Oracle may place a small temporary hold, which is released.

## Step 2: Open web ports in Oracle's network firewall

Oracle blocks everything except SSH by default.

1. Menu ☰ → **Networking → Virtual Cloud Networks**.
2. If no VCN exists, click **Start VCN Wizard → Create VCN with Internet Connectivity → Next → Create**.
3. Open the VCN → **Security Lists** (or *Security* tab) → **Default Security List** → **Add Ingress Rules**. Add two
   rules:

   | Source CIDR | IP Protocol | Destination Port |
   |---|---|---|
   | `0.0.0.0/0` | TCP | `80` |
   | `0.0.0.0/0` | TCP | `443` |

   You may also add UDP 443 (HTTP/3). It is optional.

## Step 3: Create the free server

Menu ☰ → **Compute → Instances → Create instance**:

| Setting | Value |
|---|---|
| Name | `smart-clinic` |
| Image | **Canonical Ubuntu 24.04** (or 22.04) |
| Shape | *Change shape* → **Ampere** → **VM.Standard.A1.Flex** → **4 OCPU, 24 GB** RAM (the full Always Free allowance; 2 OCPU / 12 GB also works) |
| Networking | the VCN from step 2, **public subnet**, *Assign a public IPv4 address* = yes |
| SSH keys | **Generate a key pair** → *Download private key* (keep it safe, e.g. `C:\Users\you\.ssh\oracle.key`) |
| Boot volume | 100 GB (Always Free includes 200 GB in total) |

Click **Create**. When it shows *Running*, copy the **Public IP address**.

**"Out of capacity for shape VM.Standard.A1.Flex"** is common. Try one of these:

- try again later (capacity frees up during the day);
- pick another *Availability domain*;
- use 2 OCPU / 12 GB;
- upgrade the account to *Pay As You Go*. You still pay nothing while you stay inside the Always Free limits; set a
  budget alert of $1 to be safe. Pay As You Go also stops Oracle from reclaiming "idle" free servers.

> Do not use the AMD *VM.Standard.E2.1.Micro* shape. Its 1 GB of RAM cannot run this stack.

## Step 4: Connect and prepare the server

On Windows (PowerShell), first make the key private, or SSH refuses it:

```powershell
icacls C:\Users\you\.ssh\oracle.key /inheritance:r /grant:r "$($env:USERNAME):R"
```

Then upload the project and connect. Replace `<IP>` with your server's public IP:

```powershell
scp -i C:\Users\you\.ssh\oracle.key smart-clinic-saas.zip ubuntu@<IP>:~
ssh -i C:\Users\you\.ssh\oracle.key ubuntu@<IP>
```

On the server:

```bash
sudo apt-get update && sudo apt-get install -y unzip
unzip smart-clinic-saas.zip && cd smart-clinic-saas
bash deploy/oracle/prepare-server.sh
exit                       # log out once so the docker group applies
```

`prepare-server.sh` does five things:

- installs Docker and Compose;
- opens 80/443 in Ubuntu's own firewall (Oracle images reject them by default, even after step 2);
- adds 4 GB swap;
- enables automatic security updates;
- saves the firewall rules so they survive reboots.

## Step 5: Choose your web address

HTTPS certificates need a name, not a bare IP. Pick one:

- **Zero setup, using sslip.io.** If your IP is `141.147.10.20`, the address is `141-147-10-20.sslip.io`. It already
  points to your server.
- **Nicer name, using DuckDNS (free).** Sign in at duckdns.org, create e.g. `myclinic`, and set its IP to your server's
  IP. The address is `myclinic.duckdns.org`.
- **Your own domain.** Create an `A` record pointing to the server IP.

## Step 6: Generate secrets

Reconnect with `ssh -i ... ubuntu@<IP>`, then:

```bash
cd ~/smart-clinic-saas
bash deploy/oracle/make-env.sh
```

It asks for the domain (it suggests the sslip.io name) and **your email**. That email becomes the platform
super-admin once you sign up with it. It writes `.env` with fresh random keys and private permissions.

**Copy `.env` to your password manager.** `FIELD_ENCRYPTION_KEY` is required to read encrypted patient fields; if it
is lost, that data is unrecoverable.

## Step 7: Check the images exist for ARM, then start

```bash
for i in mongo:7.0 redis:7.4-alpine clamav/clamav-debian:1.4 caddy:2.8 axllent/mailpit:v1.20 nginx:1.27-alpine eclipse-temurin:21-jre; do
  printf '%-28s ' "$i"; docker manifest inspect "$i" | grep -q '"arm64"' && echo arm64-OK || echo MISSING-ARM64
done
```

Every line should say `arm64-OK`. Then start the stack:

```bash
docker compose -f docker-compose.yml -f docker-compose.cloud.yml up -d --build
```

What to expect:

- The first build takes **10–20 minutes**: Maven downloads its dependencies, then the frontend builds.
- After the first start, ClamAV needs another 3–5 minutes to download virus signatures.
- File uploads are refused until ClamAV is ready (fail-closed). Everything else works immediately.

Tip: if the build drops on a slow connection, build one image at a time, then start:

```bash
docker compose -f docker-compose.yml -f docker-compose.cloud.yml build api
docker compose -f docker-compose.yml -f docker-compose.cloud.yml build web
docker compose -f docker-compose.yml -f docker-compose.cloud.yml up -d
```

## Step 8: Verify

```bash
docker compose -f docker-compose.yml -f docker-compose.cloud.yml ps        # api "healthy", caddy/web "running"
docker compose -f docker-compose.yml -f docker-compose.cloud.yml logs caddy | grep -i "certificate obtained"
curl -sI https://<your-domain> | head -1                                     # HTTP/2 200
curl -s -o /dev/null -w '%{http_code}\n' https://<your-domain>/api/v1/plans  # 401 = API reached through Caddy (login required)
```

Then open `https://<your-domain>` in your browser on any device:

1. **Sign up** with the admin email you gave in step 6 and create your organization (a 14-day trial starts).
2. Open **Security** (user menu → Security, `/security`) and **turn on two-factor authentication** with an authenticator app. The super-admin
   console requires it on a public server.
3. The super-admin console is at `https://<your-domain>/admin`.

Emails (invites, password reset, verification) are captured by Mailpit, not delivered. To read them, open a tunnel
from your PC:

```powershell
ssh -i C:\Users\you\.ssh\oracle.key -L 8025:127.0.0.1:8025 ubuntu@<IP>
```

Leave that window open, then browse to `http://localhost:8025`.

To send real emails, put an SMTP provider in `.env` (e.g. Brevo's free tier) and set
`REQUIRE_EMAIL_VERIFICATION=true`. Then re-run the `up -d` command from step 7.

## Step 9: Backups, restarts, updates

**Restarts.** Every container has `restart: unless-stopped` and Docker starts at boot, so the app comes back by itself
after a reboot.

**Nightly backup.** This dumps the database, the uploaded documents and `.env` to `~/backups` and keeps 14 days.

```bash
mkdir -p ~/backups
(crontab -l 2>/dev/null; echo '30 2 * * * cd $HOME/smart-clinic-saas && bash deploy/oracle/backup.sh >> $HOME/backups/backup.log 2>&1') | crontab -
bash deploy/oracle/backup.sh            # run once now to test
```

Copy backups off the server now and then, from your PC:

```powershell
scp -i C:\Users\you\.ssh\oracle.key -r ubuntu@<IP>:backups .
```

**Deploying a new version.** Upload the new zip and unzip it over the folder (your `.env` is kept). Then run:

```bash
bash deploy/oracle/update.sh            # backup → rebuild → restart
```

**Useful commands:**

```bash
alias dc='docker compose -f docker-compose.yml -f docker-compose.cloud.yml'
dc logs -f api            # follow backend logs
dc restart api            # restart one service
dc down                   # stop (data volumes are kept)
```

---

## Troubleshooting

| Symptom | Cause / fix |
|---|---|
| Browser can't connect at all | Port 80/443 blocked. Check the **Security List** rules (step 2), then on the server run `sudo iptables -L INPUT -n --line-numbers`: the ACCEPT rules for 80/443 must be **above** the REJECT line. Re-run `prepare-server.sh` if not. |
| Caddy logs show `challenge failed` / no certificate | The domain doesn't point to this server yet (`nslookup <domain>` from your PC), or port 80 is blocked (same fix as above). Caddy retries automatically. |
| `api` stays *unhealthy* | `dc logs api \| tail -50`. A missing secret means `.env` wasn't created: run `make-env.sh`. |
| `no matching manifest for linux/arm64` | That image has no ARM build. Re-check step 7. If ClamAV is the problem, temporarily set `SCANNER_TYPE: none` under `api.environment` in `docker-compose.cloud.yml` (uploads are then **not** scanned) or move to an x86 VPS. |
| Login works but the page logs you out on refresh | You opened `http://` instead of `https://`. The refresh cookie is HTTPS-only. |
| Oracle stopped the server ("idle reclamation") | Always Free servers with very low usage for 7 days can be reclaimed. Upgrade the account to Pay As You Go (still free inside the limits) to prevent this. |

## Security notes for this setup

- Only Caddy (80/443) and SSH (22) are reachable from the internet. MongoDB, Redis, ClamAV, Mailpit, and the
  health/metrics port are internal to Docker.
- Secrets are unique to your server (`make-env.sh`). The demo profile has **no** built-in keys, so the API refuses to
  start without them.
- HTTPS is enforced: HSTS, `Secure` refresh cookies, and CORS limited to your own domain.
- For extra hardening, restrict SSH (port 22) in the Security List to your own IP address.

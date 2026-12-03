# Public HTTPS address from your own PC/VM with ngrok (free, no card)

The app keeps running in your Ubuntu VM. An `ngrok` container opens an outbound tunnel and gives it a fixed public
address like `https://name-word-1234.ngrok-free.app`. This needs:

- no router or port-forwarding changes;
- no VirtualBox port rules.

```
Phone / any browser ──https──► ngrok cloud ──tunnel──► [VM] ngrok container ──► web (nginx) ──/api──► api
```

> **Demo data only.** The app is online only while the VM is running. It is stored on your disk with no off-site
> backups. Never enter real patient data.

## 1. Get your free ngrok token and domain (5 minutes)

1. Sign up at **dashboard.ngrok.com** (free, no card).
2. Left menu: **Getting Started → Your Authtoken**. Copy the token.
3. Left menu: **Domains** (or *Universal Gateway → Domains*). Your free account has one static domain, e.g.
   `name-word-1234.ngrok-free.app`. If none is listed, click **+ New Domain** / *Create Domain*. Copy it.

## 2. Put the new project version in the VM

Copy the new `smart-clinic-saas.zip` into the VM the same way you did before. Then, in the VM:

```bash
cd ~
mv smart-clinic-saas smart-clinic-saas-old          # keep the old folder until the new one works
unzip smart-clinic-saas.zip
cd smart-clinic-saas
```

Your local test data lives in Docker volumes, not in the folder, so it is kept.

## 3. Set up (once)

```bash
bash deploy/ngrok/tunnel.sh setup
```

It asks for three things:

- the authtoken (hidden while you paste);
- the domain;
- **your email**, which becomes the super-admin after you sign up with it.

It then writes `.env.ngrok` with fresh random secrets. **Save a copy of `.env.ngrok`** (password manager or USB). Its
`FIELD_ENCRYPTION_KEY` is needed to read the encrypted data.

## 4. Start

```bash
bash deploy/ngrok/tunnel.sh up
```

- It stops the local test stack first. Its data is kept, and you can bring it back later with `docker compose up -d`.
- It then builds and starts the public stack. The first time takes 10–20 minutes. When it finishes, it prints your
  public address.
- The public stack, named `smart-clinic-public`, has **its own empty database** and its own keys. Your local test
  data is not exposed.

## 5. Use it

1. On any device (your Windows host, your phone), open `https://<your-domain>`.
2. The first visit shows an ngrok notice page ("You are about to visit…"). Click **Visit Site**. Every visitor sees it
   once; it's part of the free plan.
3. **Sign up** with your admin email and create the organization.
4. Open **Security** (`/security`) and turn on two-factor authentication. The super-admin console at `/admin` requires
   it.
5. Emails are captured, not delivered. Read them in the VM at `http://localhost:8025`.

## Everyday commands

```bash
bash deploy/ngrok/tunnel.sh url       # print the public address
bash deploy/ngrok/tunnel.sh status    # health of every container
bash deploy/ngrok/tunnel.sh logs api  # follow backend logs (also: ngrok, web, mongo …)
bash deploy/ngrok/tunnel.sh down      # stop (data kept)
bash deploy/ngrok/tunnel.sh up        # start again (fast after the first build)
bash deploy/ngrok/tunnel.sh backup    # database + documents + .env.ngrok → ~/backups
```

**Back to the local test stack:**

```bash
bash deploy/ngrok/tunnel.sh down
docker compose up -d
```

**Auto-start:** the containers restart by themselves when the VM boots, because they use `restart: unless-stopped`.
To keep the VM running without a window, in VirtualBox right-click the VM → **Start → Headless Start**. Also stop
Windows from sleeping (Settings → Power → Sleep: *Never*) while you need the app online.

## Troubleshooting

| Symptom | Fix |
|---|---|
| `ERR_NGROK_8012` / "failed to complete tunnel connection" | The web container isn't up yet. Run `tunnel.sh status`, then `tunnel.sh logs web`. |
| `ERR_NGROK_4018` / authentication failed | The authtoken is wrong. Edit `.env.ngrok`, then `tunnel.sh down && tunnel.sh up`. |
| `ERR_NGROK_334` / endpoint already online | The same domain is running somewhere else (another PC or terminal). Stop it there. |
| ngrok logs say the domain is not reserved / not found | Copy the domain exactly as shown in the dashboard's **Domains** page into `.env.ngrok`. |
| Tunnel stops with a "limit exceeded" error | You used up the free plan's monthly traffic. Wait for the monthly reset or upgrade on ngrok. |
| `api` unhealthy | `tunnel.sh logs api`. A missing secret means `setup` wasn't run. |
| Logged out on every refresh | You opened an `http://` address. Always use the `https://` ngrok address. |
| Page loads but the API calls fail | Check that `APP_DOMAIN` in `.env.ngrok` exactly matches the address in the browser. |

The free plan includes one static domain and a monthly traffic allowance, which is fine for demos. Check ngrok's
pricing page for the current limits.

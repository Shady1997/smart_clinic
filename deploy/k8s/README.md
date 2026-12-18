# Smart Clinic on Kubernetes (K3s)

Phase 1 of the plan: the same app, now running as several copies on Kubernetes, built only from free and open-source
parts. The Docker setup (`deploy/ngrok/tunnel.sh`) keeps working; you can switch between the two.

| Part | What it does | Licence |
|---|---|---|
| K3s | Kubernetes itself, one install command, secrets stored encrypted | Apache 2.0 |
| Traefik (built into K3s) | Entry point for web traffic | MIT |
| cert-manager (server mode) | Free HTTPS certificates from Let's Encrypt | Apache 2.0 |
| MongoDB 7 (replica set) | Database | SSPL (free to use, not OSI-approved) |
| Valkey | Sign-in rate limits (open-source Redis) | BSD-3 |
| RabbitMQ + STOMP | Live updates between API copies (chat, notifications, calls) | MPL 2.0 |
| SeaweedFS | Uploaded files, S3-compatible, shared by all copies | Apache 2.0 |
| ClamAV | Virus scan of uploads | GPL 2.0 |
| Mailpit | Catches emails while SMTP isn't set up | MIT |
| Whisper / Ollama (optional) | Speech-to-text / own AI model | MIT |
| Argo CD (optional) | Deploys from Git | Apache 2.0 |

Paid services (WhatsApp, Paymob, Stripe, external AI) stay exactly as set in `.env` — off unless you turn them on.
ngrok is only used on the test machine to keep your current address; on a real server your own domain replaces it.

## Layout

```
deploy/k8s/
  k8s.sh            the one command (install, deploy, status, logs, migrate, backup, …)
  base/             everything shared
    app/            namespace smart-clinic:       web ×1-2, api ×2-4, mailpit, ingress
    data/           namespace smart-clinic-data:  mongo, valkey, rabbitmq, seaweedfs, clamav, daily backup
  components/       added by k8s.sh from .env: voice (Whisper), ollama, ngrok, without-clamav, ops (GlitchTip,
                    Uptime Kuma), dicom (Orthanc image archive + OHIF viewer)
  overlays/wsl      one test machine (default)
  overlays/server   3+ machines: 3 database members, API scales 2-4 under load, HTTPS on your domain
  argocd/           optional GitOps setup
```

## On your WSL Ubuntu VM

Needs: systemd on (you have it — OpenSearch runs under it), Docker (to build the images), about 8 GB of memory free.

```bash
cd ~/smart_clinic
bash deploy/ngrok/tunnel.sh down          # 1. stop the Docker setup (frees memory and the ngrok address; data kept)
bash deploy/k8s/k8s.sh install            # 2. once: installs K3s (asks for your sudo password)
bash deploy/k8s/k8s.sh deploy             # 3. builds the app and starts everything (first time 15-25 min)
bash deploy/k8s/k8s.sh status             # every pod should become Running / 1/1
```

Open `https://customary-cocoa-enclosure.ngrok-free.dev` (or `http://localhost` on the PC).
The cluster starts with an **empty database**. To bring your Docker data over (the Docker copy isn't changed):

```bash
bash deploy/ngrok/tunnel.sh up            # the Docker setup must run while copying
bash deploy/k8s/k8s.sh migrate            # copies the database and uploaded files into the cluster
bash deploy/ngrok/tunnel.sh down
```

Everyday commands:

```bash
bash deploy/k8s/k8s.sh deploy             # after changing code or .env
bash deploy/k8s/k8s.sh deploy --no-build  # after changing only .env (faster)
bash deploy/k8s/k8s.sh logs api           # follow the API logs of all copies (also: web, mongo, rabbitmq, …)
bash deploy/k8s/k8s.sh mail               # emails at http://localhost:8025
bash deploy/k8s/k8s.sh scale 3            # three API copies
bash deploy/k8s/k8s.sh backup             # backup now → backups/k8s/
bash deploy/k8s/k8s.sh stop               # stop the cluster to free memory; start brings it back
bash deploy/k8s/k8s.sh realtime           # repair live updates ("Broker not available")
```

Back to Docker at any time: `bash deploy/k8s/k8s.sh stop` then `bash deploy/ngrok/tunnel.sh up`.

**Small machine?** Put `K8S_CLAMAV=false` in `.env` to leave out the virus scanner (~2 GB). Testing only.

## What changed in the app (so several copies can run)

- **Live updates**: `REALTIME_BROKER=relay` sends chat, notification and call events through RabbitMQ's STOMP
  plugin, so a message sent by one copy reaches a user connected to another. Docker keeps the in-memory broker
  (`simple`, the default). Each browser session's queue expires an hour after it disconnects.
- **Files**: stored in SeaweedFS over S3 (`STORAGE_TYPE=s3`). The S3 client only sends checksums S3 requires, which
  self-hosted stores accept.
- **Background jobs**: already safe — each job is claimed atomically in MongoDB, so no extra locking was needed.
- **Health**: Kubernetes asks `/actuator/health/readiness` (includes the database) before sending traffic, and
  `/actuator/health/liveness` to restart a stuck copy. Shutdown waits up to 25 s for requests in flight.
- **Web**: nginx's settings (DNS server, API address, trusted proxy range) are filled in when the container starts,
  so the same image works in Docker and Kubernetes. `/healthz` answers without calling the API.

## Integrity, crash reports and uptime (Phase 1)

- **Tamper-evident audit log**: every audit entry is linked into a SHA-256 hash chain within a minute of being
  written (collection `audit_chain`, insert-only). Admin → **Integrity** shows whether the chain is intact and can
  re-check it; it is also checked every night (metric `smartclinic_audit_chain_broken`). Each chain's latest hash is
  written to the log (`AUDIT_CHAIN_HEAD`), so a copy exists outside the database.
- **Restore test**: every night, 90 minutes after the backup, the newest backup is restored into a throw-away
  database and counted (`k8s.sh restore-test` runs it now). The result appears in Admin → Integrity; a test older
  than 36 hours shows as out of date. Targets: RPO 24 h, RTO 4 h. The Docker backup container does the same.
- **Crash reports**: `K8S_OPS=true` adds GlitchTip. Create the account and project (`k8s.sh errors`), put the DSN in
  `ERROR_TRACKING_DSN`, then `deploy --no-build`. Server errors and browser errors are sent with personal data
  removed (no names, numbers, emails, Arabic text or request bodies).
- **Uptime and status page**: Uptime Kuma (`k8s.sh status-page`). Suggested checks are listed in
  `components/ops/uptime-kuma.yaml`.

## Images and clinics' own web addresses (Phases 3–5)

- **DICOM viewer**: `DICOM_ENABLED=true` in `.env`, then `k8s.sh deploy` adds Orthanc (50 GB volume in
  `smart-clinic-data`, reachable only from the app namespace). Details: `documentation/integrations.md`.
- **Clinics' own domains**: after a clinic verifies its domain (Settings → Website), run `bash deploy/k8s/k8s.sh domains`
  to route it here (with a Let's Encrypt certificate in server mode). Run it again whenever a clinic adds a domain.

## Settings in `.env`

| Setting | Default | Meaning |
|---|---|---|
| `K8S_MODE` | `wsl` | `server` = real servers: your domain from `APP_DOMAIN`, Let's Encrypt HTTPS, 3 database members |
| `K8S_CLAMAV` | `true` | `false` leaves out the virus scanner |
| `K8S_OPS` | `false` | `true` adds GlitchTip and Uptime Kuma (~1 GB) |
| `K8S_REGISTRY` | (empty) | server mode with several machines: where `deploy` pushes the images |
| `K8S_MONGO_*`, `K8S_VALKEY_PASSWORD`, `K8S_RABBITMQ_PASSWORD`, `K8S_S3_*` | generated | created on the first deploy; **keep them** (back up `.env`) |

Everything else in `.env` is passed to the app unchanged. Empty values fall back to the same defaults as Docker.

## Security

- Secrets come from `.env` and are stored encrypted by K3s (`--secrets-encryption`); they are never in Git.
- The database requires sign-in: the app's own user can only read and write `smart_clinic_db`.
- Network policies: only the app's namespace can reach the databases and the AI services.
- Health and metrics (port 8081) are never on the public entry point.
- Containers drop Linux privileges where the image allows it; namespaces enforce the Kubernetes "baseline" rules
  (the data namespace allows the backup's host folder).

## Real servers (later phase)

1. Three Ubuntu servers; on the first: `K8S_MODE=server` and `APP_DOMAIN=clinic.example.com` in `.env`, the domain
   pointing at the server, ports 80 and 443 open; `bash deploy/k8s/k8s.sh install`.
2. Join the others with the K3s agent command (`/var/lib/rancher/k3s/server/node-token`).
3. Images: set `K8S_REGISTRY` to a registry all servers can pull from (e.g. Harbor, Apache 2.0), then `deploy`.
4. Storage over several machines: Longhorn (Apache 2.0) instead of K3s's local disks; off-site backups with Velero.
5. Optional: Argo CD (`bash deploy/k8s/k8s.sh argocd`, then `deploy/k8s/argocd/application.yaml`).

Not yet in the cluster: Prometheus/Grafana and OpenSearch keep running outside it as today. The API exposes
metrics on the `api-management` Service (port 8081, with `prometheus.io/*` annotations) for when monitoring moves in.

## Troubleshooting

| Symptom | Fix |
|---|---|
| `api` pods restart a few times on the first deploy | Normal while the database user is being created; it settles in 1-3 min. |
| `rabbitmq-0` in CrashLoopBackOff, log says "Cookie file … must be accessible by owner only" | Fixed in the manifests (the pod resets the file before starting). `deploy` replaces a crash-looping pod that has old settings; by hand: `kubectl -n smart-clinic-data delete pod rabbitmq-0`. |
| Chat says "Reconnecting…" / "Broker not available" | The API can't sign in to RabbitMQ (usually the password in `.env` changed after RabbitMQ's first start): `bash deploy/k8s/k8s.sh realtime`. `deploy` also does this every time. |
| ngrok log: "failed to fetch CRL … asn1: structure error" | The network returns something unreadable for ngrok's certificate-revocation download. Fixed: the agent skips only that check (`components/ngrok/ngrok-agent.yml`; Docker: `deploy/ngrok/ngrok-agent.yml`). |
| Browser shows ERR_NGROK_3200 "endpoint is offline" | The ngrok pod has no tunnel. It now restarts itself within ~2 minutes; at once: `kubectl -n smart-clinic rollout restart deploy/ngrok`. Make sure Docker's ngrok is stopped (`bash deploy/ngrok/tunnel.sh down`). |
| `ngrok` pod restarts with "already online" | The Docker ngrok still runs: `bash deploy/ngrok/tunnel.sh down`. |
| Uploads fail with "scanner unavailable" | ClamAV is still downloading signatures (up to 15 min on first start): `k8s.sh logs clamav`. |
| Pod `Pending` | Not enough memory: `kubectl describe pod <name> -n <namespace>`; try `K8S_CLAMAV=false`. |
| Anything else | `bash deploy/k8s/k8s.sh status`, then `logs <part>`. |

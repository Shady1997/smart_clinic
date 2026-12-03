#!/usr/bin/env bash
# Publish the app running on this machine at a fixed free https://<name>.ngrok-free.app address.
#   bash deploy/ngrok/tunnel.sh setup   # once: asks for your ngrok token + domain + admin email, writes .env.ngrok
#   bash deploy/ngrok/tunnel.sh up      # build + start (first time 10-20 min), then prints the public URL
#   bash deploy/ngrok/tunnel.sh url     # show the public address
#   bash deploy/ngrok/tunnel.sh status  # container health
#   bash deploy/ngrok/tunnel.sh logs [service]
#   bash deploy/ngrok/tunnel.sh down    # stop (data is kept)
#   bash deploy/ngrok/tunnel.sh backup  # database + documents + .env.ngrok → ~/backups
set -euo pipefail
cd "$(dirname "$0")/../.."
ENV_FILE=.env.ngrok
dc() { docker compose --env-file "$ENV_FILE" -f docker-compose.yml -f docker-compose.tunnel.yml "$@"; }
need_env() { [[ -f $ENV_FILE ]] || { echo "No $ENV_FILE yet — run: bash deploy/ngrok/tunnel.sh setup"; exit 1; }; }
domain() { grep -E '^APP_DOMAIN=' "$ENV_FILE" | cut -d= -f2-; }

case "${1:-help}" in
  setup)
    if [[ -f $ENV_FILE && "${FORCE:-}" != "yes" ]]; then
      echo "$ENV_FILE already exists — not overwriting (its FIELD_ENCRYPTION_KEY protects the data already stored)."
      echo "To change only the token/domain, edit $ENV_FILE. To start completely over: FORCE=yes … setup, then 'down -v'."
      exit 1
    fi
    echo "1) https://dashboard.ngrok.com → Your Authtoken → copy it."
    read -rsp "   Paste your ngrok authtoken: " NGROK_AUTHTOKEN; echo
    [[ ${#NGROK_AUTHTOKEN} -ge 20 ]] || { echo "That doesn't look like an authtoken."; exit 1; }
    echo "2) https://dashboard.ngrok.com → Domains → your free domain (looks like name-word-1234.ngrok-free.app)."
    read -rp  "   Your ngrok domain: " APP_DOMAIN
    APP_DOMAIN="${APP_DOMAIN#https://}"; APP_DOMAIN="${APP_DOMAIN#http://}"; APP_DOMAIN="${APP_DOMAIN%%/*}"
    [[ "$APP_DOMAIN" == *.* ]] || { echo "A domain is required."; exit 1; }
    read -rp  "3) Your email (becomes the platform super-admin after you sign up with it): " ADMIN_EMAIL
    [[ "$ADMIN_EMAIL" == *@* ]] || { echo "A valid email is required."; exit 1; }
    rand() { openssl rand -base64 "$1" | tr -d '\n=+/' | cut -c1-"$2"; }
    umask 077
    cat > "$ENV_FILE" <<ENV
# Generated $(date -u +%Y-%m-%dT%H:%M:%SZ) by deploy/ngrok/tunnel.sh — KEEP PRIVATE, back it up (password manager).
APP_DOMAIN=${APP_DOMAIN}
NGROK_AUTHTOKEN=${NGROK_AUTHTOKEN}
PLATFORM_ADMIN_EMAILS=${ADMIN_EMAIL}
JWT_SECRET=$(rand 64 64)
FIELD_ENCRYPTION_KEY=$(openssl rand -base64 32)
IDENTITY_HMAC_KEY=$(rand 48 48)
PAYMENT_SANDBOX_SECRET=$(rand 32 32)
PLATFORM_ADMIN_REQUIRE_MFA=true
REQUIRE_EMAIL_VERIFICATION=false
ENV
    chmod 600 "$ENV_FILE"
    echo; echo "Saved $ENV_FILE for https://${APP_DOMAIN}. Next: bash deploy/ngrok/tunnel.sh up"
    ;;
  up)
    need_env
    if docker compose -p smart-clinic ps -q 2>/dev/null | grep -q .; then
      echo "Stopping the local test stack first (its data is kept)…"; docker compose -p smart-clinic down
    fi
    dc up -d --build
    echo "Waiting for the API to become healthy (first start can take a few minutes)…"
    for _ in $(seq 1 90); do
      [[ "$(docker inspect -f '{{.State.Health.Status}}' "$(dc ps -q api)" 2>/dev/null)" == healthy ]] && break; sleep 5
    done
    dc ps
    echo; echo "Public address:  https://$(domain)"
    echo "Mail viewer (on this VM):  http://localhost:8025"
    ;;
  url)    need_env; echo "https://$(domain)";;
  status) need_env; dc ps;;
  logs)   need_env; shift; dc logs -f --tail=100 "$@";;
  down)   need_env; shift; dc down "$@";;
  backup)
    need_env
    DEST="${BACKUP_DIR:-$HOME/backups}"; STAMP="$(date -u +%Y-%m-%dT%H%M%SZ)"; mkdir -p "$DEST"; umask 077
    dc exec -T mongo mongodump --quiet --archive --gzip --db smart_clinic_db > "$DEST/public-mongo-$STAMP.archive.gz"
    dc exec -T api tar -C /app/data -czf - documents > "$DEST/public-documents-$STAMP.tar.gz"
    cp "$ENV_FILE" "$DEST/public-env-$STAMP"
    echo "Backup written to $DEST";;
  *) sed -n '2,10p' "$0";;
esac

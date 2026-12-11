#!/usr/bin/env bash
# Publish the app running on this machine at your fixed free https://<name>.ngrok-free.app (or .dev) address.
# All settings live in the single config file .env (project root).
#   bash deploy/ngrok/tunnel.sh setup   # once: creates .env if needed, asks for ngrok token + domain + admin email
#   bash deploy/ngrok/tunnel.sh up      # build + start (first time 10-20 min), then prints the public URL
#   bash deploy/ngrok/tunnel.sh url     # show the public address
#   bash deploy/ngrok/tunnel.sh status  # container health
#   bash deploy/ngrok/tunnel.sh logs [service]
#   bash deploy/ngrok/tunnel.sh down    # stop (data is kept)
#   bash deploy/ngrok/tunnel.sh backup  # database + documents + .env → ~/backups
set -euo pipefail
cd "$(dirname "$0")/../.."
source scripts/lib-env.sh
dc() {
  local extra=()
  [[ "$(env_get MONITORING_ENABLED 2>/dev/null)" == "true" ]] && extra=(-f docker-compose.monitoring.yml)
  docker compose -f docker-compose.yml -f docker-compose.tunnel.yml "${extra[@]}" "$@"
}
need_env() {
  [[ -f .env || -f .env.ngrok ]] || { echo "No .env yet — run: bash deploy/ngrok/tunnel.sh setup"; exit 1; }
  [[ -f .env.ngrok ]] && bash scripts/configure.sh >/dev/null   # move settings of older versions into .env
  for k in NGROK_AUTHTOKEN APP_DOMAIN JWT_SECRET; do
    [[ -n "$(env_get $k)" ]] || { echo "$k is empty in .env — run: bash deploy/ngrok/tunnel.sh setup"; exit 1; }
  done
}

case "${1:-help}" in
  setup)
    bash scripts/configure.sh
    if [[ -z "$(env_get NGROK_AUTHTOKEN)" ]]; then
      echo "1) https://dashboard.ngrok.com → Your Authtoken → copy it."
      read -rsp "   Paste your ngrok authtoken: " tok; echo
      [[ ${#tok} -ge 20 ]] || { echo "That doesn't look like an authtoken."; exit 1; }
      env_set NGROK_AUTHTOKEN "$tok"
    fi
    if [[ -z "$(env_get APP_DOMAIN)" ]]; then
      echo "2) https://dashboard.ngrok.com → Domains → your free domain (e.g. name-word-1234.ngrok-free.dev)."
      read -rp "   Your ngrok domain: " d
      d="${d#https://}"; d="${d#http://}"; d="${d%%/*}"
      [[ "$d" == *.* ]] || { echo "A domain is required."; exit 1; }
      env_set APP_DOMAIN "$d"
    fi
    current_admin="$(env_get PLATFORM_ADMIN_EMAILS)"
    if [[ -z "$current_admin" || "$current_admin" == "admin@smartclinic.local" ]]; then
      read -rp "3) Your email (becomes the platform super-admin after you sign up with it): " e
      [[ "$e" == *@* ]] || { echo "A valid email is required."; exit 1; }
      env_set PLATFORM_ADMIN_EMAILS "$e"
    fi
    echo; echo "Saved in .env for https://$(env_get APP_DOMAIN). Next: bash deploy/ngrok/tunnel.sh up"
    ;;
  up)
    need_env
    if docker compose -p smart-clinic ps -q 2>/dev/null | grep -q .; then
      echo "Stopping the local stack first (its data is kept)…"; docker compose -p smart-clinic down
    fi
    dc up -d --build
    echo "Waiting for the API to become healthy (first start can take a few minutes)…"
    for _ in $(seq 1 90); do
      [[ "$(docker inspect -f '{{.State.Health.Status}}' "$(dc ps -q api)" 2>/dev/null)" == healthy ]] && break; sleep 5
    done
    dc ps
    if [[ "$(docker inspect -f '{{.State.Health.Status}}' "$(dc ps -q api)" 2>/dev/null)" != healthy ]]; then
      echo; echo "!! The API is not healthy, so the site will show errors (502). Last API log lines:"
      dc logs --tail=60 api
      echo; echo "Memory on this machine:"; free -h 2>/dev/null || true
      echo "Look for 'APPLICATION FAILED TO START', 'OutOfMemory' or 'Killed' above, and send these lines for help."
    fi
    echo; echo "Public address:  https://$(env_get APP_DOMAIN)"
    echo "Mail viewer (on this machine, when using Mailpit):  http://localhost:8025"
    ;;
  url)    need_env; echo "https://$(env_get APP_DOMAIN)";;
  status) need_env; dc ps;;
  logs)   need_env; shift; dc logs -f --tail=100 "$@";;
  down)   need_env; shift; dc down "$@";;
  backup)
    need_env
    DEST="${BACKUP_DIR:-$HOME/backups}"; STAMP="$(date -u +%Y-%m-%dT%H%M%SZ)"; mkdir -p "$DEST"; umask 077
    dc exec -T mongo mongodump --quiet --archive --gzip --db smart_clinic_db > "$DEST/public-mongo-$STAMP.archive.gz"
    dc exec -T api tar -C /app/data -czf - documents > "$DEST/public-documents-$STAMP.tar.gz"
    cp .env "$DEST/public-env-$STAMP"
    echo "Backup written to $DEST";;
  *) sed -n '2,11p' "$0";;
esac

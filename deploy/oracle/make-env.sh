#!/usr/bin/env bash
# Prepares the single config file .env for a cloud server: secrets (scripts/configure.sh), public domain, admin email.
#   bash deploy/oracle/make-env.sh                    # asks for domain + admin email
#   APP_DOMAIN=clinic.duckdns.org ADMIN_EMAIL=me@x.com bash deploy/oracle/make-env.sh
# Keep a copy of .env somewhere safe (password manager): FIELD_ENCRYPTION_KEY is needed to read encrypted data.
set -euo pipefail
cd "$(dirname "$0")/../.."
bash scripts/configure.sh
source scripts/lib-env.sh
PUBLIC_IP="$(curl -fsS4 --max-time 5 https://ifconfig.me 2>/dev/null || true)"
SUGGESTED="${PUBLIC_IP:+${PUBLIC_IP//./-}.sslip.io}"
APP_DOMAIN="${APP_DOMAIN:-$(env_get APP_DOMAIN)}"
if [[ -z "${APP_DOMAIN:-}" ]]; then
  read -rp "Public domain for the app [${SUGGESTED:-e.g. myclinic.duckdns.org}]: " APP_DOMAIN
  APP_DOMAIN="${APP_DOMAIN:-$SUGGESTED}"
fi
[[ -n "$APP_DOMAIN" ]] || { echo "A domain is required (HTTPS certificates are issued for a name, not a bare IP)."; exit 1; }
APP_DOMAIN="${APP_DOMAIN#https://}"; APP_DOMAIN="${APP_DOMAIN#http://}"; APP_DOMAIN="${APP_DOMAIN%%/*}"
if [[ -z "${ADMIN_EMAIL:-}" ]]; then
  read -rp "Your email (becomes the platform super-admin once you sign up with it): " ADMIN_EMAIL
fi
[[ "$ADMIN_EMAIL" == *@* ]] || { echo "A valid email is required."; exit 1; }

env_set APP_DOMAIN "$APP_DOMAIN"
env_set PLATFORM_ADMIN_EMAILS "$ADMIN_EMAIL"
echo
echo "Saved in .env for https://${APP_DOMAIN}  (admin: ${ADMIN_EMAIL})"
echo "Email, AI, payments and notifications: edit .env (see the comments in it)."
echo "Next:  docker compose -f docker-compose.yml -f docker-compose.cloud.yml up -d --build"

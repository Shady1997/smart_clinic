#!/usr/bin/env bash
# Writes .env (next to docker-compose.yml) with fresh random secrets and your public domain.
#   bash deploy/oracle/make-env.sh                    # asks for domain + admin email
#   APP_DOMAIN=clinic.duckdns.org ADMIN_EMAIL=me@x.com bash deploy/oracle/make-env.sh
# Keep a copy of .env somewhere safe (password manager): FIELD_ENCRYPTION_KEY is needed to read encrypted data.
set -euo pipefail
cd "$(dirname "$0")/../.."
if [[ -f .env && "${FORCE:-}" != "yes" ]]; then
  echo ".env already exists — NOT overwriting (losing FIELD_ENCRYPTION_KEY makes existing data unreadable)."
  echo "To start over on a fresh database only:  FORCE=yes bash deploy/oracle/make-env.sh"
  exit 1
fi

PUBLIC_IP="$(curl -fsS4 --max-time 5 https://ifconfig.me 2>/dev/null || true)"
SUGGESTED="${PUBLIC_IP:+${PUBLIC_IP//./-}.sslip.io}"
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

rand() { openssl rand -base64 "$1" | tr -d '\n=+/' | cut -c1-"$2"; }
umask 077
cat > .env <<ENV
# Generated $(date -u +%Y-%m-%dT%H:%M:%SZ) by deploy/oracle/make-env.sh — KEEP PRIVATE, back it up offline.
APP_DOMAIN=${APP_DOMAIN}
PLATFORM_ADMIN_EMAILS=${ADMIN_EMAIL}

JWT_SECRET=$(rand 64 64)
FIELD_ENCRYPTION_KEY=$(openssl rand -base64 32)
IDENTITY_HMAC_KEY=$(rand 48 48)
PAYMENT_SANDBOX_SECRET=$(rand 32 32)

# Super-admin console requires an authenticator app (MFA). Leave true on a public server.
PLATFORM_ADMIN_REQUIRE_MFA=true

# --- Email --------------------------------------------------------------------------------------------
# Default: emails are captured by Mailpit (not delivered). Open it through an SSH tunnel (see the guide).
# To deliver real emails, fill in a provider (e.g. Brevo free tier: smtp-relay.brevo.com:587) and set
# REQUIRE_EMAIL_VERIFICATION=true.
REQUIRE_EMAIL_VERIFICATION=false
# MAIL_FROM=Smart Clinic <no-reply@your-verified-domain.com>
# SMTP_HOST=smtp-relay.brevo.com
# SMTP_PORT=587
# SMTP_USERNAME=
# SMTP_PASSWORD=
# SMTP_AUTH=true
# SMTP_STARTTLS=true
ENV
chmod 600 .env
echo
echo "Wrote .env for https://${APP_DOMAIN}  (admin: ${ADMIN_EMAIL})"
echo "Next:  docker compose -f docker-compose.yml -f docker-compose.cloud.yml up -d --build"

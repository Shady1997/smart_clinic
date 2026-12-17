#!/usr/bin/env bash
# Creates the single config file ".env" (from .env.example) and fills in any empty secrets with random values.
# Safe to run again: it never overwrites values you have set.   Usage:  bash scripts/configure.sh
set -euo pipefail
cd "$(dirname "$0")/.."
command -v openssl >/dev/null || { echo "openssl is required (Ubuntu: sudo apt install openssl)."; exit 1; }
source scripts/lib-env.sh

if [[ ! -f .env ]]; then
  cp .env.example .env
  echo "Created .env from .env.example"
fi
chmod 600 .env 2>/dev/null || true

# Earlier versions kept the ngrok setup in .env.ngrok — bring those values (and their keys!) over once.
if [[ -f .env.ngrok ]]; then
  for k in APP_DOMAIN NGROK_AUTHTOKEN PLATFORM_ADMIN_EMAILS JWT_SECRET FIELD_ENCRYPTION_KEY IDENTITY_HMAC_KEY PAYMENT_SANDBOX_SECRET; do
    v="$(ENV_FILE=.env.ngrok env_get "$k")"
    if [[ -n "$v" && -z "$(env_get "$k")" ]]; then env_set "$k" "$v"; fi
  done
  mv .env.ngrok .env.ngrok.migrated
  echo "Moved your ngrok settings and keys from .env.ngrok into .env (old file kept as .env.ngrok.migrated)."
fi

# Settings added in newer versions: append them (with the example's value) so .env stays complete.
added=()
while IFS= read -r line; do
  k="${line%%=*}"
  grep -qE "^$k=" .env || added+=("$line")
done < <(tr -d '\r' < .env.example | grep -E '^[A-Z][A-Z0-9_]*=')
if ((${#added[@]})); then
  { printf '\n# ── Added from .env.example on %s (see .env.example for what each one does) ──\n' "$(date +%F)"
    printf '%s\n' "${added[@]}"; } >> .env
  echo "Added ${#added[@]} new setting(s) to .env: $(printf '%s ' "${added[@]%%=*}")"
fi

[[ -n "$(env_get JWT_SECRET)" ]]             || env_set JWT_SECRET "$(rand_alnum 64)"
[[ -n "$(env_get FIELD_ENCRYPTION_KEY)" ]]   || env_set FIELD_ENCRYPTION_KEY "$(openssl rand -base64 32)"
[[ -n "$(env_get IDENTITY_HMAC_KEY)" ]]      || env_set IDENTITY_HMAC_KEY "$(rand_alnum 48)"
[[ -n "$(env_get PAYMENT_SANDBOX_SECRET)" ]] || env_set PAYMENT_SANDBOX_SECRET "$(rand_alnum 32)"

echo "Config file ready: $(pwd)/.env"
echo "Edit it to set email (Gmail), AI (Ollama/OpenAI/Claude), payments and notifications. Back it up — it holds your keys."

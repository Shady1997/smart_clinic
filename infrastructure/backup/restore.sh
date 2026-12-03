#!/usr/bin/env bash
# Restore an encrypted backup into a database. Use a SEPARATE, empty database for restore drills.
#   TARGET_URI=mongodb://admin:...@restore-host:27017/?authSource=admin   BACKUP_FILE=s3://smartclinic-backups/mongo/<file>
#   AGE_KEY_FILE=/secure/age-key.txt   [CONFIRM=yes to restore over a non-empty database]
set -euo pipefail
: "${TARGET_URI:?}" "${BACKUP_FILE:?}" "${AGE_KEY_FILE:?}"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT
aws s3 cp "$BACKUP_FILE" "$TMP/b.age" --only-show-errors
aws s3 cp "${BACKUP_FILE}.sha256" "$TMP/b.sha256" --only-show-errors
echo "$(cat "$TMP/b.sha256")  $TMP/b.age" | sha256sum -c -
EXTRA=()
[[ "${CONFIRM:-}" == "yes" ]] && EXTRA+=(--drop)
age -d -i "$AGE_KEY_FILE" "$TMP/b.age" | mongorestore --uri="$TARGET_URI" --archive --gzip --oplogReplay "${EXTRA[@]}"
echo "[restore] done. Verify with: mongosh \"\$TARGET_URI\" --eval 'db.getSiblingDB(\"smartclinic\").patients.countDocuments()'"

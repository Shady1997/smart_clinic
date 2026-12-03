#!/usr/bin/env bash
# Encrypted MongoDB backup → object storage. Run daily (cron/Kubernetes CronJob) from a host that can reach the database.
# Requires: mongodump, age (https://age-encryption.org), aws CLI (or MinIO mc with an S3 alias).
#   MONGO_URI=mongodb://backup:...@mongo:27017/smartclinic?replicaSet=rs0&authSource=admin
#   BACKUP_BUCKET=s3://smartclinic-backups   AGE_RECIPIENT=age1...   [RETENTION_DAYS=35]
# The backup user needs the built-in "backup" role. The age PRIVATE key must be stored offline / in a separate account.
set -euo pipefail
: "${MONGO_URI:?}" "${BACKUP_BUCKET:?}" "${AGE_RECIPIENT:?}"
RETENTION_DAYS="${RETENTION_DAYS:-35}"
STAMP="$(date -u +%Y-%m-%dT%H%M%SZ)"
FILE="smartclinic-mongo-${STAMP}.archive.gz.age"

echo "[backup] dumping database (consistent point-in-time via --oplog)…"
mongodump --uri="$MONGO_URI" --oplog --archive --gzip | age -r "$AGE_RECIPIENT" > "/tmp/${FILE}"
sha256sum "/tmp/${FILE}" | awk '{print $1}' > "/tmp/${FILE}.sha256"

echo "[backup] uploading ${FILE}…"
aws s3 cp "/tmp/${FILE}" "${BACKUP_BUCKET}/mongo/${FILE}" --only-show-errors
aws s3 cp "/tmp/${FILE}.sha256" "${BACKUP_BUCKET}/mongo/${FILE}.sha256" --only-show-errors
rm -f "/tmp/${FILE}" "/tmp/${FILE}.sha256"

echo "[backup] pruning backups older than ${RETENTION_DAYS} days…"
CUTOFF="$(date -u -d "-${RETENTION_DAYS} days" +%Y-%m-%d)"
aws s3 ls "${BACKUP_BUCKET}/mongo/" | awk '{print $4}' | while read -r f; do
  d="$(echo "$f" | sed -nE 's/^smartclinic-mongo-([0-9]{4}-[0-9]{2}-[0-9]{2}).*/\1/p')"
  if [[ -n "$d" && "$d" < "$CUTOFF" ]]; then aws s3 rm "${BACKUP_BUCKET}/mongo/${f}" --only-show-errors; fi
done
echo "[backup] done: ${FILE}"
# Documents (scans, reports) live in the object-storage bucket: enable versioning + cross-region replication there.

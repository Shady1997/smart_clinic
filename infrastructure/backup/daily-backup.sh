#!/bin/sh
# Daily backup of the database and uploaded files, kept for BACKUP_KEEP_DAYS days.
# Runs inside the "backup" container (docker-compose.yml). Files appear in the project's backups/ folder.
set -eu
HOUR="${BACKUP_HOUR:-2}"
KEEP="${BACKUP_KEEP_DAYS:-14}"
OUT=/backups
mkdir -p "$OUT"
echo "Daily backup: every day at ${HOUR}:00 (container time, UTC), keeping ${KEEP} days, into ./backups"

run_backup() {
  stamp="$(date -u +%Y-%m-%dT%H%M%SZ)"
  if mongodump --quiet --uri "mongodb://mongo:27017/?directConnection=true" --db smart_clinic_db --archive="$OUT/db-$stamp.archive.gz" --gzip; then
    tar -C /documents -czf "$OUT/documents-$stamp.tar.gz" . 2>/dev/null || true
    echo "$(date -u) backup written: db-$stamp.archive.gz"
    # Prove it restores (result shown in Admin → Integrity). Needs /restore-test.sh mounted (docker-compose.yml).
    [ -f /restore-test.sh ] && sh /restore-test.sh "$OUT" "mongodb://mongo:27017/?directConnection=true" || true
  else
    echo "$(date -u) backup FAILED (database not reachable?)" >&2
    rm -f "$OUT/db-$stamp.archive.gz"
  fi
  find "$OUT" -maxdepth 1 -type f \( -name 'db-*.archive.gz' -o -name 'documents-*.tar.gz' \) -mtime "+$KEEP" -delete
}

# One backup shortly after start (so there is always a recent copy), then daily.
sleep 120
run_backup
while true; do
  now_h=$(date -u +%H | sed 's/^0//'); now_m=$(date -u +%M | sed 's/^0//')
  wait=$(( ((HOUR - now_h + 24) % 24) * 3600 - now_m * 60 ))
  [ "$wait" -le 0 ] && wait=$(( wait + 86400 ))
  sleep "$wait"
  run_backup
done

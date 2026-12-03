#!/usr/bin/env bash
# Nightly backup for the single-VM demo: database dump + uploaded documents + .env, kept for 14 days.
#   bash deploy/oracle/backup.sh                         # manual run
#   crontab -e  →  30 2 * * * cd $HOME/smart-clinic-saas && bash deploy/oracle/backup.sh >> $HOME/backups/backup.log 2>&1
# Copy ~/backups off the server regularly (e.g. scp to your PC, or Oracle Object Storage free 20 GB).
set -euo pipefail
cd "$(dirname "$0")/../.."
DEST="${BACKUP_DIR:-$HOME/backups}"; KEEP_DAYS="${KEEP_DAYS:-14}"
STAMP="$(date -u +%Y-%m-%dT%H%M%SZ)"
mkdir -p "$DEST"; umask 077
C="docker compose -f docker-compose.yml -f docker-compose.cloud.yml"

$C exec -T mongo mongodump --quiet --archive --gzip --db smart_clinic_db > "$DEST/mongo-$STAMP.archive.gz"
$C exec -T api tar -C /app/data -czf - documents > "$DEST/documents-$STAMP.tar.gz"
cp .env "$DEST/env-$STAMP"
find "$DEST" -type f \( -name 'mongo-*' -o -name 'documents-*' -o -name 'env-*' \) -mtime +"$KEEP_DAYS" -delete
echo "[backup] $STAMP → $DEST ($(du -sh "$DEST" | cut -f1) total)"
# Restore (into the running stack — overwrites data!):
#   docker compose ... exec -T mongo mongorestore --drop --archive --gzip < mongo-<stamp>.archive.gz
#   docker compose ... exec -T api tar -C /app/data -xzf - < documents-<stamp>.tar.gz

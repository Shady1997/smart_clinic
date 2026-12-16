#!/bin/sh
# Restore test: proves the newest database backup can really be restored.
#   restore-test.sh <backup folder> <live MongoDB URI>
# Starts a throw-away MongoDB inside this container, restores the newest db-*.archive.gz into it, counts what came
# back, and writes the result into the live database (collection ops_checks), where the platform admin console
# (Admin → Integrity) shows it. Exit code 1 when the test fails. Used by the Docker backup container and by the
# Kubernetes CronJob restore-test (deploy/k8s/base/data/restore-test.sh is a copy — keep both in step).
set -u
DIR="${1:-/backups}"
LIVE="${2:-mongodb://mongo:27017/?directConnection=true}"
MAX_AGE_HOURS="${MAX_AGE_HOURS:-36}"
start=$(date +%s)
ok=true
reason=""
latest="$(ls -1t "$DIR"/db-*.archive.gz 2>/dev/null | head -1)"
collections=0; documents=0; organizations=0; age_h=-1

if [ -z "$latest" ]; then
  ok=false; reason="no backup file found in $DIR"
else
  age_h=$(( ( $(date +%s) - $(date -r "$latest" +%s) ) / 3600 ))
  [ "$age_h" -gt "$MAX_AGE_HOURS" ] && { ok=false; reason="newest backup is ${age_h} hours old"; }
  rm -rf /tmp/restore-db && mkdir -p /tmp/restore-db
  if mongod --dbpath /tmp/restore-db --port 27999 --bind_ip 127.0.0.1 --wiredTigerCacheSizeGB 0.25 --fork --logpath /tmp/restore-db.log >/dev/null; then
    if mongorestore --quiet --port 27999 --archive="$latest" --gzip; then
      collections=$(mongosh --quiet --port 27999 smart_clinic_db --eval 'db.getCollectionNames().length')
      documents=$(mongosh --quiet --port 27999 smart_clinic_db --eval 'db.getCollectionNames().reduce((s, c) => s + db.getCollection(c).estimatedDocumentCount(), 0)')
      organizations=$(mongosh --quiet --port 27999 smart_clinic_db --eval 'db.organizations.countDocuments()')
      [ "${collections:-0}" -gt 0 ] || { ok=false; reason="the restored database is empty"; }
    else
      ok=false; reason="mongorestore failed"
    fi
    mongod --dbpath /tmp/restore-db --shutdown >/dev/null 2>&1 || true
  else
    ok=false; reason="could not start the test database"
  fi
  rm -rf /tmp/restore-db
fi

secs=$(( $(date +%s) - start ))
name="$(basename "${latest:-none}")"
if [ "$ok" = true ]; then
  summary="Restored $name: $collections collections, $documents documents, $organizations organizations in ${secs}s"
else
  summary="FAILED ($reason) — $name"
fi
echo "$summary"
mongosh --quiet "$LIVE" --eval "
  db.getSiblingDB('smart_clinic_db').ops_checks.insertOne({
    type: 'RESTORE_TEST', ok: $ok, at: new Date(), summary: $(printf '%s' "$summary" | sed 's/\\/\\\\/g; s/"/\\"/g; s/^/"/; s/$/"/'),
    details: { file: '$name', collections: ${collections:-0}, documents: ${documents:-0}, organizations: ${organizations:-0}, backupAgeHours: $age_h, seconds: $secs }
  })" >/dev/null || echo "could not record the result in the live database" >&2
[ "$ok" = true ]

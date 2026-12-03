#!/usr/bin/env bash
# Deploy a new version: back up, rebuild, restart. Run from the project folder after replacing the code.
set -euo pipefail
cd "$(dirname "$0")/../.."
bash deploy/oracle/backup.sh
docker compose -f docker-compose.yml -f docker-compose.cloud.yml up -d --build
docker image prune -f >/dev/null
docker compose -f docker-compose.yml -f docker-compose.cloud.yml ps

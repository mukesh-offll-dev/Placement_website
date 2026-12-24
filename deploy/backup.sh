#!/usr/bin/env bash
# Backs up the production database and uploaded files. Run daily from cron (see DEPLOYMENT.md).
# Restore: see "Restore a backup" in DEPLOYMENT.md.
set -euo pipefail
cd "$(dirname "$0")"
# Read only the keys this script needs (the file may hold values with spaces or JSON).
env_get() { grep -E "^$1=" .env | tail -1 | cut -d= -f2- | sed -e "s/^['\"]//" -e "s/['\"]$//" || true; }
POSTGRES_USER=$(env_get POSTGRES_USER); POSTGRES_DB=$(env_get POSTGRES_DB)
BACKUP_DIR=$(env_get BACKUP_DIR); BACKUP_KEEP_DAYS=$(env_get BACKUP_KEEP_DAYS)
COMPOSE="docker compose -f docker-compose.prod.yml --env-file .env"
DIR="${BACKUP_DIR:-/var/backups/gces-placement}"
KEEP="${BACKUP_KEEP_DAYS:-14}"
STAMP=$(date +%Y%m%d-%H%M%S)
mkdir -p "$DIR"

$COMPOSE exec -T postgres pg_dump -U "${POSTGRES_USER:-placement}" -d "${POSTGRES_DB:-placement_cell}" -Fc > "$DIR/db-$STAMP.dump"
$COMPOSE exec -T backend tar -C /app -czf - uploads > "$DIR/uploads-$STAMP.tar.gz" 2>/dev/null || true

find "$DIR" -name 'db-*.dump' -mtime +"$KEEP" -delete
find "$DIR" -name 'uploads-*.tar.gz' -mtime +"$KEEP" -delete
echo "Backup written: $DIR/db-$STAMP.dump"

#!/usr/bin/env bash
# Deploys (or updates) the production stack from the production branch.
#   ./deploy/deploy.sh          pull the latest production branch, rebuild, restart, check health
#   ./deploy/deploy.sh --no-pull rebuild what is checked out now
set -euo pipefail
cd "$(dirname "$0")"
COMPOSE="docker compose -f docker-compose.prod.yml --env-file .env"

[ -f .env ] || { echo "deploy/.env is missing: cp .env.production.example .env and fill it in." >&2; exit 1; }
grep -q "CHANGE_ME" .env && { echo "deploy/.env still has CHANGE_ME values." >&2; exit 1; }

if [ "${1:-}" != "--no-pull" ]; then
  branch=$(git rev-parse --abbrev-ref HEAD)
  [ "$branch" = "production" ] || { echo "Checked out branch is '$branch', expected 'production'." >&2; exit 1; }
  git fetch --quiet origin production
  git merge --ff-only --quiet origin/production
fi
echo "Deploying $(git rev-parse --short HEAD): $(git log -1 --pretty=%s)"

# Back up the database before every update (skipped on the very first deploy).
if $COMPOSE ps --status running postgres 2>/dev/null | grep -q postgres; then
  ./backup.sh
fi

$COMPOSE build --pull
$COMPOSE up -d --remove-orphans

echo -n "Waiting for the backend to be healthy"
for _ in $(seq 1 60); do
  state=$($COMPOSE ps --format '{{.Service}} {{.Health}}' | awk '$1=="backend"{print $2}')
  [ "$state" = "healthy" ] && { echo " ok"; break; }
  echo -n "."; sleep 5
done
[ "$state" = "healthy" ] || { echo; echo "Backend did not become healthy. Logs:"; $COMPOSE logs --tail=80 backend; exit 1; }

$COMPOSE ps
docker image prune -f >/dev/null
echo "Deployed."

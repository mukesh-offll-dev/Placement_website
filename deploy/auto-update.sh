#!/usr/bin/env bash
# Optional: run every 5 minutes from cron. Deploys only when the production branch on GitHub has new commits.
set -euo pipefail
cd "$(dirname "$0")"
git fetch --quiet origin production
if [ "$(git rev-parse HEAD)" != "$(git rev-parse origin/production)" ]; then
  ./deploy.sh >> /var/log/gces-placement-deploy.log 2>&1
fi

#!/usr/bin/env bash
# Builds and (re)starts the Meta simulator on the staging server, from a copy of the repo in ~/meta-simulator/app:
#   bash ~/meta-simulator/app/infra/simulator/start.sh
# Staging's Caddy serves it at https://sim.<staging address>, so deploy Hatch first (it creates the shared network).
# The first run writes ~/meta-simulator/.env with a generated page password and app secret. Later runs keep them.
set -euo pipefail

ENV_FILE="$HOME/meta-simulator/.env"
HERE="$(cd "$(dirname "$0")" && pwd)"
SITE_ADDRESS="sim.62-83-135-66.sslip.io"
NETWORK="hatch-simulator"
COMPOSE=(docker compose --env-file "$ENV_FILE" -f "$HERE/docker-compose.yml")

ensure_secret() {
    grep -q "^$1=" "$ENV_FILE" && return
    echo "$1=$(openssl rand -hex 24)" >> "$ENV_FILE"
    echo "==> Generated $1 in $ENV_FILE"
}

ensure_setting() {
    grep -q "^$1=" "$ENV_FILE" && return
    echo "$1=$2" >> "$ENV_FILE"
    echo "==> Set $1=$2 in $ENV_FILE"
}

umask 077
mkdir -p "$(dirname "$ENV_FILE")"
touch "$ENV_FILE"
ensure_secret SIMULATOR_PASSWORD
ensure_secret SIMULATOR_APP_SECRET
ensure_setting SIMULATOR_WEBHOOK_URL "https://62-83-135-66.sslip.io/webhooks/meta"

if ! docker network inspect "$NETWORK" > /dev/null 2>&1; then
    echo "==> The $NETWORK network doesn't exist yet. Deploy Hatch first (node infra/deploy.mjs): its compose creates it."
    exit 1
fi

echo "==> Building and starting the simulator"
"${COMPOSE[@]}" up -d --build
docker image prune -f > /dev/null
"${COMPOSE[@]}" ps --format "{{.Service}}: {{.Status}}"
echo "==> Open https://$SITE_ADDRESS and sign in as hatch, with SIMULATOR_PASSWORD from $ENV_FILE"

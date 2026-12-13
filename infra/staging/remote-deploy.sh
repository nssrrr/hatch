#!/usr/bin/env bash
# Runs on the staging server, right after infra/deploy.mjs has copied the code into ~/hatch/app. Builds and (re)starts everything.
set -euo pipefail

ENV_FILE="$HOME/hatch/.env"
SITE_ADDRESS="${SITE_ADDRESS:-62-83-135-66.sslip.io}"
COMPOSE=(docker compose --env-file "$ENV_FILE" -f docker-compose.yml -f docker-compose.staging.yml --profile apps)

# Secrets live only on the server. Each one is generated the first time it's needed, then kept across deploys.
# The optional second argument is the length in bytes (24 by default).
ensure_secret() {
    grep -q "^$1=" "$ENV_FILE" && return
    echo "$1=$(openssl rand -hex "${2:-24}")" >> "$ENV_FILE"
    echo "==> Generated $1 in $ENV_FILE"
}

ensure_setting() {
    grep -q "^$1=" "$ENV_FILE" && return
    echo "$1=$2" >> "$ENV_FILE"
    echo "==> Set $1=$2 in $ENV_FILE"
}

umask 077
touch "$ENV_FILE"
ensure_secret POSTGRES_PASSWORD
ensure_secret PLATFORM_DB_PASSWORD
ensure_secret CONNECTOR_DB_PASSWORD
ensure_secret ENGINE_DB_PASSWORD
ensure_secret INBOX_DB_PASSWORD
ensure_secret RABBITMQ_PASSWORD
ensure_secret KEYCLOAK_DB_PASSWORD
ensure_secret KEYCLOAK_ADMIN_PASSWORD
ensure_secret GATEWAY_CLIENT_SECRET
# The password for Mailpit's inbox page at mail.<address> (user hatch)
ensure_secret MAILPIT_PASSWORD
ensure_secret META_VERIFY_TOKEN
# AES-256 key for WhatsApp access tokens. Losing it makes stored tokens unreadable: back up .env before rebuilding the server.
ensure_secret HATCH_ENCRYPTION_KEY 32
# The engine's own AES-256 key, for the workspaces' webhook signing secrets. The same warning: back up .env.
ensure_secret ENGINE_ENCRYPTION_KEY 32
ensure_setting HATCH_APP_URL "https://$SITE_ADDRESS"
ensure_setting KEYCLOAK_URL "https://auth.$SITE_ADDRESS"
# Meta's app secret can't be generated: it comes from the Meta app dashboard, and I add it myself
grep -q "^META_APP_SECRET=." "$ENV_FILE" || echo "==> WARNING: META_APP_SECRET is not set in $ENV_FILE. The connector refuses every Meta webhook until it is."

cd "$HOME/hatch/app/infra"
echo "==> Building images and starting containers"
"${COMPOSE[@]}" up -d --build --remove-orphans
# ~/hatch/app is replaced on every deploy, but a running container keeps the Caddyfile it started with (the bind mount
# holds on to the deleted file). Compose only recreates Caddy when its image changes, so recreate it every time.
"${COMPOSE[@]}" up -d --no-deps --force-recreate caddy
# Keycloak keeps gzipped copies of theme files inside its container, and a restart doesn't clear them, so a changed Hatch
# sign-in theme would still be served old. Recreate Keycloak, but only when the theme's files changed: it takes ~30 s.
THEME_HASH_FILE="$HOME/hatch/.keycloak-theme-hash"
theme_hash=$(find keycloak/themes -type f -print0 | sort -z | xargs -0 sha256sum | sha256sum | cut -d' ' -f1)
if [ "$theme_hash" != "$(cat "$THEME_HASH_FILE" 2>/dev/null)" ]; then
    echo "==> The sign-in theme changed: recreating Keycloak"
    "${COMPOSE[@]}" up -d --no-deps --force-recreate --wait keycloak
    echo "$theme_hash" > "$THEME_HASH_FILE"
fi
docker image prune -f > /dev/null
"${COMPOSE[@]}" ps --format "{{.Service}}: {{.Status}}"

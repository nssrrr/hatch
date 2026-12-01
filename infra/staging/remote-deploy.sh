#!/usr/bin/env bash
# Runs on the staging server, right after infra/deploy.mjs has copied the code into ~/hatch/app. Builds and (re)starts everything.
set -euo pipefail

ENV_FILE="$HOME/hatch/.env"
COMPOSE=(docker compose --env-file "$ENV_FILE" -f docker-compose.yml -f docker-compose.staging.yml --profile apps)

# Secrets live only on the server: created once with random values, then kept across deploys
create_env_file() {
    umask 077
    cat > "$ENV_FILE" <<EOF
POSTGRES_PASSWORD=$(openssl rand -hex 24)
PLATFORM_DB_PASSWORD=$(openssl rand -hex 24)
CONNECTOR_DB_PASSWORD=$(openssl rand -hex 24)
ENGINE_DB_PASSWORD=$(openssl rand -hex 24)
INBOX_DB_PASSWORD=$(openssl rand -hex 24)
RABBITMQ_PASSWORD=$(openssl rand -hex 24)
EOF
    echo "==> Created $ENV_FILE with new random passwords"
}

[ -f "$ENV_FILE" ] || create_env_file

cd "$HOME/hatch/app/infra"
echo "==> Building images and starting containers"
"${COMPOSE[@]}" up -d --build --remove-orphans
docker image prune -f > /dev/null
"${COMPOSE[@]}" ps --format "{{.Service}}: {{.Status}}"

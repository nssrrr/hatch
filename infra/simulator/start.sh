#!/usr/bin/env bash
# Builds and (re)starts the Meta simulator on its own server. From the root of a copy of the repo:
#   bash infra/simulator/start.sh 203-0-113-7.sslip.io      the first time: the address it answers on
#   bash infra/simulator/start.sh                           after that
# The first run writes ~/meta-simulator/.env with a generated page password and app secret. Later runs keep them.
# Uses Docker where it's installed, otherwise rootless Podman with podman-compose.
set -euo pipefail

ENV_FILE="$HOME/meta-simulator/.env"
HERE="$(cd "$(dirname "$0")" && pwd)"
ENGINE=docker
command -v docker > /dev/null || ENGINE=podman
COMPOSE=(docker compose --env-file "$ENV_FILE" -f "$HERE/docker-compose.yml")
[ "$ENGINE" = podman ] && COMPOSE=(podman-compose --env-file "$ENV_FILE" -f "$HERE/docker-compose.yml")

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

setting() {
    grep "^$1=" "$ENV_FILE" | cut -d= -f2-
}

# Rootless Podman has no daemon. Linger keeps the containers running after logout, and podman-restart starts them
# again after a reboot.
survive_logout_and_reboot() {
    [ "$ENGINE" = podman ] || return 0
    loginctl enable-linger || echo "==> WARNING: couldn't turn on linger, so the simulator stops when you log out. As root: loginctl enable-linger $(whoami)"
    systemctl --user enable --quiet podman-restart.service
}

umask 077
mkdir -p "$(dirname "$ENV_FILE")"
touch "$ENV_FILE"
[ -n "${1:-}" ] && ensure_setting SITE_ADDRESS "$1"
if [ -z "$(setting SITE_ADDRESS)" ]; then
    echo "==> No address yet. Run it again with the address it should answer on, e.g. 203-0-113-7.sslip.io for a server at 203.0.113.7"
    exit 1
fi
ensure_secret SIMULATOR_PASSWORD
ensure_secret SIMULATOR_APP_SECRET
ensure_setting SIMULATOR_WEBHOOK_URL "https://62-83-135-66.sslip.io/webhooks/meta"

echo "==> Building and starting the simulator with $ENGINE"
# podman-compose keeps a running container even when its image was just rebuilt, so recreate them every time
"${COMPOSE[@]}" up -d --build --force-recreate
"$ENGINE" image prune -f > /dev/null
survive_logout_and_reboot
"${COMPOSE[@]}" ps
echo "==> Open https://$(setting SITE_ADDRESS) and sign in as hatch, with SIMULATOR_PASSWORD from $ENV_FILE"

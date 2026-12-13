#!/usr/bin/env bash
# Gives an existing hatch realm's hatch-gateway client the app address hatch-realm.json gives a new one: root and base URL,
# the sign-in callback, web origin and where sign-out may return to. --import-realm skips a realm that already exists, so
# a new HATCH_APP_URL (staging moving to hatchbot.chat, 2026-12-13) only reaches the client through this. Change both together.
# Runs inside the Keycloak container, with its environment (the admin password, HATCH_APP_URL):
#   docker compose -f infra/docker-compose.yml exec -T keycloak bash < infra/keycloak/apply-site-address.sh
set -euo pipefail

KCADM=/opt/keycloak/bin/kcadm.sh
CONFIG=/tmp/kcadm.config
# The file holds an admin session: remove it however the script ends
trap 'rm -f "$CONFIG"' EXIT

# < /dev/null: bash reads this script from stdin, which kcadm must not swallow
"$KCADM" config credentials --config "$CONFIG" --server http://localhost:8180 --realm master --user admin --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" < /dev/null
CLIENT_ID=$("$KCADM" get clients -r hatch --config "$CONFIG" -q clientId=hatch-gateway --fields id --format csv --noquotes < /dev/null)
[ -n "$CLIENT_ID" ] || { echo "No hatch-gateway client in the hatch realm" >&2; exit 1; }
"$KCADM" update "clients/$CLIENT_ID" -r hatch --config "$CONFIG" -f - <<JSON
{
  "rootUrl": "$HATCH_APP_URL",
  "baseUrl": "$HATCH_APP_URL",
  "redirectUris": ["$HATCH_APP_URL/api/auth/callback/keycloak"],
  "webOrigins": ["$HATCH_APP_URL"],
  "attributes": { "post.logout.redirect.uris": "$HATCH_APP_URL/*" }
}
JSON
"$KCADM" get "clients/$CLIENT_ID" -r hatch --config "$CONFIG" --fields 'rootUrl,redirectUris,webOrigins,attributes(post.logout.redirect.uris)' < /dev/null

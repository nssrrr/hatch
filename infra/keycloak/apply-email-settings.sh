#!/usr/bin/env bash
# Gives an existing hatch realm the email settings hatch-realm.json gives a new one (018): verify email on sign-up,
# Keycloak's SMTP server, a verify-email link that lasts 24 hours, and Hatch's email theme. Change both together.
# Runs inside the Keycloak container, with its environment (the admin password, SMTP_HOST, SMTP_PORT, MAIL_FROM, and
# SMTP_AUTH, SMTP_STARTTLS, SMTP_USER, SMTP_PASSWORD for a real provider). Keycloak masks the password when it's read back:
#   docker compose -f infra/docker-compose.yml exec -T keycloak bash < infra/keycloak/apply-email-settings.sh
set -euo pipefail

KCADM=/opt/keycloak/bin/kcadm.sh
CONFIG=/tmp/kcadm.config
# The file holds an admin session: remove it however the script ends
trap 'rm -f "$CONFIG"' EXIT

# < /dev/null: bash reads this script from stdin, which kcadm must not swallow
"$KCADM" config credentials --config "$CONFIG" --server http://localhost:8180 --realm master --user admin --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" < /dev/null
"$KCADM" update realms/hatch --config "$CONFIG" -f - <<JSON
{
  "verifyEmail": true,
  "emailTheme": "hatch",
  "smtpServer": { "host": "$SMTP_HOST", "port": "$SMTP_PORT", "from": "$MAIL_FROM", "fromDisplayName": "Hatch", "auth": "$SMTP_AUTH", "user": "$SMTP_USER", "password": "$SMTP_PASSWORD", "ssl": "false", "starttls": "$SMTP_STARTTLS" },
  "attributes": { "actionTokenGeneratedByUserLifespan.verify-email": "86400" }
}
JSON
"$KCADM" get realms/hatch --config "$CONFIG" --fields 'verifyEmail,emailTheme,smtpServer(*)' < /dev/null

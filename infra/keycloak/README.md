# Keycloak (local)

- Sign-in pages for the `hatch` realm: http://localhost:8180/realms/hatch/account
- Admin console: http://localhost:8180/admin, user `admin`, password `admin` (local only; staging generates its own)
- `hatch-realm.json` is imported the first time Keycloak starts on an empty database. Later edits to the file don't apply to an existing realm: change it in the admin console too, or wipe the `keycloak` database to re-import.
- Placeholders like `${HATCH_APP_URL}` and `${GATEWAY_CLIENT_SECRET}` are filled from Keycloak's environment (see `infra/docker-compose.yml`).

## Staging

- Sign-in pages: https://auth.62-83-135-66.sslip.io/realms/hatch/account
- The admin console is blocked on the public address. Open it through an SSH tunnel, then go to http://localhost:8180/admin:
  `ssh -i claude-kit/ssh/keys/claude_ed25519.pem -L 8180:localhost:8180 claude@62.83.135.66`
- The admin user is `admin`. Its password is `KEYCLOAK_ADMIN_PASSWORD` in `~/hatch/.env` on the server, generated on the first deploy.

## Local test account

Registered through the normal sign-up page while building 002. It only exists in your local Keycloak database.

- Email: `demo@hatch.test`
- Password: `Sv32dX0rb7ai-aYZ`

# Keycloak (local)

- Sign-in pages for the `hatch` realm: http://localhost:8180/realms/hatch/account
- Admin console: http://localhost:8180/admin, user `admin`, password `admin` (local only; staging generates its own)
- `hatch-realm.json` is imported the first time Keycloak starts on an empty database. Later edits to the file don't apply to an existing realm: change it in the admin console too, or wipe the `keycloak` database to re-import.
- Placeholders like `${HATCH_APP_URL}` and `${GATEWAY_CLIENT_SECRET}` are filled from Keycloak's environment (see `infra/docker-compose.yml`).

## Email verification and Mailpit (018)

- New accounts verify their email before they can sign in (`verifyEmail`), and existing unverified accounts are asked at their next sign-in. The link lasts 24 hours; the "verify your email" page can send it again.
- Keycloak sends the email over SMTP to `SMTP_HOST:SMTP_PORT` from `MAIL_FROM` (Keycloak's environment in `infra/docker-compose.yml`): Mailpit by default, which keeps every email instead of delivering it.
- Mailpit's inbox: http://localhost:8025 locally. On staging, https://mail.hatchbot.chat, user `hatch`, password `MAILPIT_PASSWORD` in `~/hatch/.env` (generated on deploy). It gets nothing while staging sends through Gmail (below).
- **Staging sends through Gmail (since 2026-12-13).** `~/hatch/.env` sets `SMTP_HOST=smtp.gmail.com`, `SMTP_PORT=587`, `SMTP_AUTH=true`, `SMTP_STARTTLS=true`, and `SMTP_USER` and `MAIL_FROM` to `myhatchbot@gmail.com`. `SMTP_PASSWORD` is that account's app password (it needs 2-Step Verification). Only Ahmad sets it, straight on the server. Keycloak keeps it in the realm and shows it masked. Gmail caps a free account at a few hundred emails a day. Back to Mailpit: remove those lines, redeploy, and run `apply-email-settings.sh` again.
- netcup blocked outgoing mail ports (25, 465, 587) on the server until Ahmad asked them to open them (2026-12-13). If sending stops, check that first: `timeout 8 bash -c 'exec 3<>/dev/tcp/smtp.gmail.com/587 && head -c 40 <&3'` on the server should print Gmail's `220` greeting.
- **An existing realm needs the settings once.** `hatch-realm.json` sets them on a fresh import; `apply-email-settings.sh` sets the same ones on a realm that already exists, with `kcadm.sh` inside the Keycloak container and that container's own environment, so no password is typed. Change both together.
  - Locally: `docker compose -f infra/docker-compose.yml exec -T keycloak bash < infra/keycloak/apply-email-settings.sh`
  - On staging, from the project root: `ssh -i claude-kit/ssh/keys/claude_ed25519.pem claude@62.83.135.66 'cd ~/hatch/app/infra && docker compose --env-file ../../.env -f docker-compose.yml -f docker-compose.staging.yml --profile apps exec -T keycloak bash' < infra/keycloak/apply-email-settings.sh`
  - Applied on staging on 2026-12-13. Not yet on the local realm.
- Someone stuck because mail is broken: admin console → realm **hatch** → Users → the user → tick **Email verified** → Save.
- Another provider: set the same `SMTP_*` and `MAIL_FROM` values in `~/hatch/.env` to the provider's, redeploy, and run the script again. No code.

## The Hatch sign-in theme

- `themes/hatch/login/` gives Keycloak's sign-in, register and other login pages Hatch's look: the bird, Inter, yolk buttons, the app's colours in light and dark, and Hatch's wording (`messages/messages_en.properties`). It builds on Keycloak's `keycloak.v2` theme with CSS only, so no templates are copied and an upgrade keeps working.
- `themes/hatch/email/` gives Keycloak's emails Hatch's wording ("Confirm your email for Hatch"), with messages only on top of Keycloak's `keycloak` email theme. The realm picks it with `"emailTheme": "hatch"`; an existing realm gets it from `apply-email-settings.sh`. The wording on the "Check your inbox" page lives with the rest of the sign-in wording, in `login/messages/messages_en.properties`.
- The colours copy `frontend/src/styles.scss`. Change both together.
- Compose mounts it at `/opt/keycloak/themes/hatch`. The realm picks it with `"loginTheme": "hatch"`, which a new import gets from `hatch-realm.json`. A realm that already exists needs it set once: admin console → realm **hatch** → Realm settings → Themes → Login theme → **hatch** → Save.
- Don't make it the server-wide default (`spi-theme--default`): that applies to the account and admin consoles too, which then fail with a 500.
- **Light or dark follows Hatch.** The app keeps a picked theme in the `hatch-theme` cookie, set on the app's host and every host under it (`ThemeService`). `js/hatch-theme.js` reads it in `<head>`, before the page draws. With no pick, it follows the device, as the app does. `darkMode=false` turns off Keycloak's own switch, which only follows the device. This works because sign-in is on `auth.<app host>` (and, locally, on `localhost`, where cookies ignore the port).
- **Sizes:** the card is at most 26rem wide, with 40px padding at the sides (24px on phones, 16px from the screen's edges). The boxes and the button are 40px tall, with 20px between fields and 24px between the bird and the card.
- **Changing it on staging:** the deploy recreates Keycloak when the theme's files change (`infra/staging/remote-deploy.sh`), because Keycloak keeps gzipped copies of theme files inside its container, and a restart doesn't clear them. Caddy sends `no-cache` for the theme's files, because Keycloak tells browsers to keep them for 30 days under a path that only changes with Keycloak's version. A browser that loaded the theme before 2026-12-12 20:15 needs one hard refresh.
- On staging it was set on 2026-12-12. The `master` realm (the admin console's own sign-in) also got `hatch` by mistake. That's harmless; set it back to `keycloak.v2` if the admin sign-in should look like Keycloak's.

## Staging

- Sign-in pages: https://auth.hatchbot.chat/realms/hatch/account
- The admin console is blocked on the public address. Open it through an SSH tunnel, then go to http://localhost:8180/admin:
  `ssh -i claude-kit/ssh/keys/claude_ed25519.pem -L 8180:localhost:8180 claude@62.83.135.66`
- Use Chrome for the admin console. In Brave it loops forever after you sign in: the console is on `localhost:8180` but signs in at `auth.hatchbot.chat`, and Brave's Shields block that cross-site session, so every token refresh fails (2026-12-12). Turning Shields off for both sites also works.
- The console opens on the `master` realm. Switch to **hatch** (top left) before changing Hatch's settings.
- The admin user is `admin`. Its password is `KEYCLOAK_ADMIN_PASSWORD` in `~/hatch/.env` on the server, generated on the first deploy.
- **A new app address needs the gateway client updated once.** The realm was imported with `HATCH_APP_URL` baked into the `hatch-gateway` client (root URL, sign-in callback, web origin, sign-out return), and `--import-realm` skips a realm that exists. After changing `HATCH_APP_URL` and `KEYCLOAK_URL` in `~/hatch/.env` and deploying, run `apply-site-address.sh` the same way as `apply-email-settings.sh` above. Applied on staging on 2026-12-13, for the move to `hatchbot.chat`.

## Local test account

Registered through the normal sign-up page while building 002. It only exists in your local Keycloak database.

- Email: `demo@hatch.test`
- Password: `Sv32dX0rb7ai-aYZ`

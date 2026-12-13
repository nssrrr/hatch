# 003 Staging server: technical

> **Status:** in progress · **Services:** infra, frontend (image), all services (deployed) · **Started:** 2026-12-01 · **Done:** –
> Business side: [product.md](product.md)

## Summary

Turn the netcup VPS (`62.83.135.66`, Debian 13, 4 vCPU, 8 GB RAM, 125 GB disk) into Hatch's staging server: a locked-down Debian with Docker, Caddy in front with automatic HTTPS, and Hatch running in Docker Compose, deployed from my machine with one command.

## Plan

### Approach

- **Who runs what:** `claude` gets no sudo (my call, 2026-12-01). Everything that needs root lives in `infra/server/setup.sh`, which I read and run myself as root. `claude` only joins the `docker` group, which is enough to deploy.
- **Server baseline:** Docker Engine and the Compose plugin from Docker's official apt repo for Debian trixie, with `claude` in the `docker` group. An nftables firewall allows inbound SSH (22), HTTP (80) and HTTPS (443) and drops everything else. `unattended-upgrades` handles security updates.
- **Docker and the firewall:** Docker writes its own firewall rules for published ports, which bypass the host firewall. So staging publishes only Caddy's 80 and 443. Postgres, RabbitMQ and the services stay on the internal Compose network.
- **Address and HTTPS:** there's no domain yet, so we use `62-83-135-66.sslip.io`, a free hostname that resolves to the server's IP. Caddy gets a Let's Encrypt certificate for it automatically. Switching to a real domain later is a one-line change.
- **Caddy** serves the Angular production build and proxies `/api/*`, `/ws/*` and `/webhooks/*` to the gateway. That's one origin, exactly like the dev proxy, so there's no CORS.
- **Staging Compose:** `infra/docker-compose.staging.yml` layers on the base file. It removes the host ports (`!reset`), adds the five service images (from 001 slice 4), and adds Caddy with the frontend build (a new `frontend/Dockerfile`: Node build stage, then Caddy).
- **Secrets:** a `.env` on the server only, with random passwords for the Postgres users and RabbitMQ. It's never in git. The Postgres init becomes a shell script that reads passwords from the environment; local keeps its simple defaults.
- **Deploy:** `infra/deploy.mjs`, Node like `run-all.mjs`. It packs the files git tracks plus new non-ignored files (`git ls-files -co --exclude-standard`), streams them over SSH into `~/hatch` on the server, and runs `docker compose ... up -d --build` there. Then it polls `https://…/api/status/*` until everything is `UP`. Images are built on the server, so there's no registry and nothing needs committing first.
- **SSH hardening comes last:** keys only (`PasswordAuthentication no`, `PermitRootLogin prohibit-password`). It's applied only after key login is confirmed in a second session, with the first one still open.
- Rejected: building locally and pushing to a registry (needs a registry account; it fits CI/CD later). Kubernetes (far too much for one VPS). Publishing service ports directly (exposes internals).

### Changes per service

| Part | Change |
|---|---|
| server | Docker and Compose, nftables firewall, unattended-upgrades, SSH keys only |
| infra | `docker-compose.staging.yml`, `Caddyfile`, Postgres init reading env passwords, `deploy.mjs` |
| frontend | `Dockerfile`: production build served by Caddy |
| services | None beyond the Dockerfiles from 001 slice 4. Config is already env-driven. |

### Data

Staging Postgres lives in a Docker volume on the server. No backups: it's staging, and that's a stated risk.

### Events and APIs

None new.

### Slices

1. [x] **Locked-down server with Docker.** **Done 2026-12-01.** *Needs: me running `infra/server/setup.sh` as root.* Docker and Compose installed, `claude` in the `docker` group, nftables firewall (22, 80, 443 in), unattended-upgrades on. Check: `docker run --rm hello-world` works as `claude`; from my machine only port 22 answers (80 and 443 stay closed until Caddy runs); the firewall survives a reboot.
2. [x] **HTTPS hello.** A Caddy container serves a placeholder page at `https://62-83-135-66.sslip.io` with a valid certificate. Quick and visible. Check: opens in Brave with a padlock. **Done 2026-12-01.**
3. [x] **Hatch on staging.** **Done 2026-12-01.** *Needs: 001 slice 4 (Dockerfiles).* Staging Compose, frontend image, server `.env`, `deploy.mjs`. Check: `node infra/deploy.mjs` ends with everything `UP`, and `https://…/status` shows five chicks. Only 22, 80 and 443 answer from outside.
4. [ ] **SSH keys only.** Turn off password login and root password login, after confirming key login in a second session. Check: password login refused, key login works. Needs root, so this becomes a second script that I run.
5. [ ] **A real domain.** Added 2026-12-13. Staging moves from `62-83-135-66.sslip.io` to `hatchbot.chat` (decisions.md, 2026-12-13). Check: the app, sign-in, Mailpit and the simulator all answer on the new names with valid certificates, sign-in works end to end, and a message from the simulator's phone reaches the inbox.

Order: slices 1 and 2 can happen now. Slice 3 waits for 001 slice 4.

### Risks

- **Lockout** while changing SSH or the firewall. Keep one session open and test in a second. netcup's web console is the fallback.
- **The `docker` group is root-equivalent:** anyone with the `claude` key can still get root through Docker. No sudo makes that less convenient, not impossible. The key currently sits in OneDrive; move it to `~/.ssh`.
- **Firewall vs Docker:** Debian's default `/etc/nftables.conf` starts with `flush ruleset`, which would also wipe Docker's rules on a reload. `setup.sh` replaces it with a config that only touches its own `host_firewall` table.
- **Let's Encrypt rate limits** on shared `sslip.io` names. If we hit them, buy a cheap domain.
- **Public before login exists:** until 002, anyone can open the staging app. That's fine with no real data. No real customer data goes on staging before login.
- **No backups** of staging data.

## Implementation notes

**Slice 1 (server baseline):** `infra/server/setup.sh`, which I ran as root:

- Docker 29.10 and Compose v5.8 from Docker's apt repo (deb822 `docker.sources`). `claude` joins the `docker` group.
- `unattended-upgrades` is enabled through debconf, so `APT::Periodic::Unattended-Upgrade "1"`.
- `/etc/nftables.conf` holds only an `inet host_firewall` table: input policy drop; established, loopback and ICMP allowed; TCP 22, 80 and 443 allowed. It's re-created idempotently (declare, delete, define) and never runs `flush ruleset`. nftables and Docker both start at boot.

**Slice 2 (HTTPS hello):**

- `infra/docker-compose.staging.yml` layers on the base file. It uses `ports: !reset []` for Postgres and RabbitMQ, sets `restart: unless-stopped`, and adds `caddy:2-alpine`, which publishes 80, 443 and 443/udp.
- `infra/staging/Caddyfile` serves `infra/staging/placeholder/` at `{$SITE_ADDRESS}`, which defaults to `62-83-135-66.sslip.io`. Caddy got a Let's Encrypt certificate (issuer YE2, valid to 2027-02-28) on first start, and HTTP redirects to HTTPS (308).
- For now the files get to the server with `scp -r infra claude@…:~/hatch/`, and Caddy starts with `docker compose -f docker-compose.yml -f docker-compose.staging.yml up -d caddy` from `~/hatch/infra`. `deploy.mjs` replaces this in slice 3.

**Slice 3 (Hatch on staging):**

- `infra/deploy.mjs`, run from my machine with `node infra/deploy.mjs`:
  - Takes `git ls-files --cached --others --exclude-standard`, so ignored files like the SSH key, `.env`, `node_modules` and `target` never leave the machine.
  - Streams them as a tarball over SSH into a fresh `~/hatch/app`, then runs `infra/staging/remote-deploy.sh` there.
  - Polls `https://…/api/status/<part>` every 5 seconds for up to 5 minutes, until all five say `UP`.
  - Works with Git's and with Windows' `tar`.
- `infra/staging/remote-deploy.sh` creates `~/hatch/.env` once, with six random `openssl rand -hex 24` secrets, mode 600, outside `~/hatch/app` so deploys never touch it. It then runs Compose with `--env-file ~/hatch/.env` and `up -d --build --remove-orphans`, and prunes old images.
- `infra/postgres/init/01-databases.sh` replaces the `.sql` file. It reads `<SERVICE>_DB_PASSWORD` (default: the service name) and passes the values as psql variables (`:'password'`), so any password is quoted safely. The base Compose file passes those variables into the Postgres container.
- `frontend/Dockerfile`: `node:24-alpine` runs `npm ci` and `ng build`, then `caddy:2-alpine` serves `dist/hatch-web/browser`. On staging, Caddy is built from this image instead of the plain Caddy image.
- `infra/staging/Caddyfile`: `/api/*`, `/ws/*` and `/webhooks/*` go to `gateway:8080`. Everything else is the app, with `try_files {path} /index.html` so page reloads work.
- `docker-compose.staging.yml` resets the ports of every container except Caddy, and sets `restart: unless-stopped` everywhere.
- The first deploy took 123 seconds, including building six images from scratch on the server.

**Slice 5 (a real domain):**

- DNS at Porkbun: two A records to `62.83.135.66`, `hatchbot.chat` and `*.hatchbot.chat`. The wildcard covers `auth.`, `mail.` and `sim.`, which the Caddyfile already builds from `{$SITE_ADDRESS}`. No AAAA record, so Let's Encrypt can't try a parked IPv6 address.
- The default address changed from `62-83-135-66.sslip.io` to `hatchbot.chat` in `remote-deploy.sh`, `docker-compose.staging.yml`, `deploy.mjs`, `infra/simulator/start.sh` and the simulator's `application.yml`.
- `remote-deploy.sh` only writes a setting that's missing, so the server's existing values had to be changed by hand: `HATCH_APP_URL`, `KEYCLOAK_URL` and `META_GRAPH_URL` in `~/hatch/.env`, and `SIMULATOR_WEBHOOK_URL` in `~/meta-simulator/.env`. Both files were backed up first, as `.env.before-hatchbot-chat`.
- Keycloak imported the realm once, with the old `HATCH_APP_URL` baked into the `hatch-gateway` client, and `--import-realm` skips a realm that exists. `infra/keycloak/apply-site-address.sh` sets the client's root URL, sign-in callback, web origin and sign-out return from `HATCH_APP_URL`, like `apply-email-settings.sh` does for email.
- The simulator reads its webhook URL at start, so it was redeployed, which forgets its subscriptions and chats.

## Problems faced

### 2026-12-01: Port 80 looked open before anything listened on it

**Problem:** Probing from my machine, port 80 "connected" while the server only listened on 22. An HTTP request then got "Connection reset".
**Why:** Something on my local network (an antivirus web shield or the ISP) accepts outgoing port 80 connections itself and resets them when the real server refuses. Port 443 and every blocked port behaved correctly.
**What we did:** Checked what the server itself listens on (`ss -tln`) rather than trusting the outside probe for port 80. Lesson: firewall checks from a home network can lie on port 80.

### 2026-12-01: curl hangs on HTTPS to the staging server

**Problem:** `curl https://62-83-135-66.sslip.io` from Git Bash connected, said "remote party requests renegotiation", then timed out. Meanwhile Caddy's logs showed the certificate was issued fine.
**Why:** Git Bash's curl uses Windows schannel, which mishandles a TLS 1.3 message after the handshake on this machine. Node (OpenSSL), the built-in browser and Brave all load the page fine.
**What we did:** Check HTTPS with Node or a browser, not that curl. The server needed no change.

### 2026-12-01: Git Bash rewrote container paths

**Problem:** `docker run … ls /srv` failed with "C:/Program Files/Git/srv: No such file or directory".
**Why:** Git Bash (MSYS) turns arguments that look like Unix paths into Windows paths before passing them on, including paths meant for inside a container.
**What we did:** Set `MSYS_NO_PATHCONV=1` for Docker commands that take container paths. `deploy.mjs` isn't affected, because Node passes arguments straight through.

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

## Bugs fixed

Log these as they happen, newest last. `/bugfix` adds them for you.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

### 2026-12-06: Browsers kept running the previous deploy's frontend
**Symptom:** Found while checking 004 slice 4 on staging. After several deploys, Brave still loaded `main-SA36BOGV.js` from an earlier deploy, while staging served `main-AXPW2EHX.js`, so the inbox showed old styles. A plain reload didn't help.
**Cause:** Caddy's `file_server` sent `index.html` with an `ETag` and `Last-Modified`, but no `Cache-Control`. Browsers then cache it on their own, typically for a tenth of the file's age, without checking back. That cached `index.html` names the previous deploy's bundles.
**Fix:** The Caddyfile sets `Cache-Control: no-cache` on everything it serves from `/srv`, so browsers check the `ETag` before using a stored copy, and get a cheap 304 when nothing changed. A copy cached before the fix stays until its own heuristic runs out, or until a hard reload.
**Test:** none automated (it's Caddy config). `curl -sI` on `/inbox`, a bundle and `/privacy.html` shows `Cache-Control: no-cache`. The API keeps the gateway's own headers. After one hard reload, Brave loads the current bundle.

### 2026-12-06: A change to the Caddyfile alone never reached the running Caddy
**Symptom:** Found while fixing the bug above. After deploying the new Caddyfile, `~/hatch/app/infra/staging/Caddyfile` had the change, but the running container's `/etc/caddy/Caddyfile` didn't, and the headers stayed the same.
**Cause:** Every deploy deletes and recreates `~/hatch/app`. A bind-mounted file stays the file the container started with, now deleted, not the new one at the same path. Compose recreates Caddy only when its image changes, and the frontend hadn't changed. Earlier Caddyfile changes only landed because the frontend image changed in the same deploy.
**Fix:** `remote-deploy.sh` recreates Caddy on every deploy (`up -d --no-deps --force-recreate caddy`). That's about a second of downtime per deploy; the certificates stay in the `caddy-data` volume.
**Test:** none automated. After the next deploy, the container's Caddyfile has the change, and the headers are there.

### 2026-12-06: After a deploy, the gateway called the wrong containers for up to 10 minutes
**Symptom:** Found while deploying 005 slice 1. `deploy.mjs` timed out with `platform: 500` and `inbox: 500`, while every container was up. The gateway logged `Connection refused: inbox-service/172.18.0.7:8084` and `platform-service/172.18.0.9:8081`, but Docker's DNS gave inbox-service `.9` and platform-service `.7`: the two had swapped addresses when they were recreated.
**Cause:** Docker's embedded DNS answers with a 600-second TTL, and Reactor Netty's resolver caches each answer for that long. The gateway wasn't recreated (its image hadn't changed), so it kept the old addresses until they expired. Only services recreated in the same deploy and given each other's old IP get refused; a service whose IP changes to a free one would time out instead.
**Fix:** `DnsConfig` registers an `HttpClientCustomizer` that caps the DNS cache at 5 seconds for Spring Cloud Gateway's routing client (WebSockets too). `MembershipClient` builds its WebClient on the same capped `HttpClient`. The Keycloak client (`KeycloakClientConfig`) keeps the default cache: Keycloak is only recreated when its image changes.
**Test:** not practical as an automated test, since it needs Docker to hand out new addresses. Checked on staging after deploying the fix. Simply recreating the two services isn't enough, because Docker handed back the same addresses. So: removed inbox-service, started a throwaway `sleep` container that took its old address (`.9`), and started inbox-service again, which got `.11`. The first status call through the gateway after inbox-service started returned 200, with no `Connection refused`. Before the fix, it would have gone to `.9` for up to 10 minutes.

## Testing

**By hand, slice 1:**
- As `claude`: groups include `docker`, and `docker run --rm hello-world` works.
- nftables and Docker are enabled at boot, and `Unattended-Upgrade "1"`.
- From outside: 5432, 5672, 15672 and 8080 get no answer (dropped). 22 is open. 443 was refused while nothing listened. For port 80, see Problems faced.

**By hand, slice 2:**
- Compose config resolved with only Caddy publishing ports (`80/tcp`, `443/tcp`, `443/udp`). Postgres and RabbitMQ publish nothing.
- Node TLS check: TLSv1.3, trusted, subject `62-83-135-66.sslip.io`, issuer Let's Encrypt YE2. The page returns 200 with "Hatch staging is up". HTTP gives a 308 to HTTPS.
- Opened in Brave and in the built-in browser.

**By hand, slice 3:**

- New Postgres init in a throwaway container: a password containing quotes worked, defaults applied where no password was given, and `platform` was refused on `inbox`.
- Locally: the staging Compose config publishes ports only for Caddy, and every container has `restart: unless-stopped`. The frontend image built in 18 seconds and holds `index.html` and its bundles in `/srv`.
- `node infra/deploy.mjs`: 117 files sent, all containers up, and all five parts `UP` within about 25 seconds of starting, 123 seconds in total.
- `https://62-83-135-66.sslip.io/status` shows "Everything's running." in Brave and in the built-in browser at phone width.
- From outside: 22 and 443 open; 5432, 5672, 15672, 8080, 8081 and 8084 dropped. On the server, Docker publishes only 80 and 443.
- `~/hatch/.env` is mode 600, owned by `claude`, with 6 secrets, and the services' database passwords aren't the defaults.
- Reloading `/status` and `/flows` returns the app. `/api/flows/x` returns platform-service's 404 through Caddy and the gateway.
- The whole stack uses 2.0 GB of 7.8 GB RAM.

**By hand, slice 5 (2026-12-13):**

- Google's and Cloudflare's resolvers give `62.83.135.66` for `hatchbot.chat`, `auth.`, `mail.` and `sim.`. There's no AAAA record.
- On the first deploy Caddy got Let's Encrypt certificates for all four names within seconds. `node infra/deploy.mjs` ended with every part `UP` at `https://hatchbot.chat`, and Keycloak's issuer is `https://auth.hatchbot.chat/realms/hatch`.
- `apply-site-address.sh` on staging: the `hatch-gateway` client now has root URL `https://hatchbot.chat`, callback `https://hatchbot.chat/api/auth/callback/keycloak`, web origin `https://hatchbot.chat` and sign-out return `https://hatchbot.chat/*`.
- `/api/auth/login/keycloak` redirects to `auth.hatchbot.chat` with the new callback, and Keycloak answers 200 with the sign-in form, not "Invalid redirect_uri". `/status` returns 200, Mailpit and the simulator 401 (their passwords), and `auth.hatchbot.chat/admin/` 404.
- The simulator was redeployed and runs with `SIMULATOR_WEBHOOK_URL=https://hatchbot.chat/webhooks/meta`.
- Still to do by me: sign in with a real account, connect Sunny Side Bakery again (the simulator's restart forgot the subscription), and send a message from its phone into the inbox.

## Decisions

In `claude-kit/decisions.md`, dated 2026-12-01:

- Staging on one netcup VPS with Docker Compose, Caddy in front, `sslip.io` until there's a domain
- Root work on the server is mine; `claude` only gets Docker

- Deploy by streaming the working tree over SSH and building on the server

## Follow-ups

- A `claude-kit/knowledge/infra.md` for the server: address, users, firewall, how to deploy.
- Backups and monitoring before any real customer data.
- CI/CD later: build images in CI, push to a registry, pull on the server.

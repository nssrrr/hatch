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
3. [ ] **Hatch on staging.** *Needs: 001 slice 4 (Dockerfiles).* Staging Compose, frontend image, server `.env`, `deploy.mjs`. Check: `node infra/deploy.mjs` ends with everything `UP`, and `https://…/status` shows five chicks. Only 22, 80 and 443 answer from outside.
4. [ ] **SSH keys only.** Turn off password login and root password login, after confirming key login in a second session. Check: password login refused, key login works. Needs root, so this becomes a second script that I run.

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

## Problems faced

### 2026-12-01: Port 80 looked open before anything listened on it

**Problem:** Probing from my machine, port 80 "connected" while the server only listened on 22. An HTTP request then got "Connection reset".
**Why:** Something on my local network (an antivirus web shield or the ISP) accepts outgoing port 80 connections itself and resets them when the real server refuses. Port 443 and every blocked port behaved correctly.
**What we did:** Checked what the server itself listens on (`ss -tln`) rather than trusting the outside probe for port 80. Lesson: firewall checks from a home network can lie on port 80.

### 2026-12-01: curl hangs on HTTPS to the staging server

**Problem:** `curl https://62-83-135-66.sslip.io` from Git Bash connected, said "remote party requests renegotiation", then timed out. Meanwhile Caddy's logs showed the certificate was issued fine.
**Why:** Git Bash's curl uses Windows schannel, which mishandles a TLS 1.3 message after the handshake on this machine. Node (OpenSSL), the built-in browser and Brave all load the page fine.
**What we did:** Check HTTPS with Node or a browser, not that curl. The server needed no change.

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

## Testing

**By hand, slice 1:**
- As `claude`: groups include `docker`, and `docker run --rm hello-world` works.
- nftables and Docker are enabled at boot, and `Unattended-Upgrade "1"`.
- From outside: 5432, 5672, 15672 and 8080 get no answer (dropped). 22 is open. 443 was refused while nothing listened. For port 80, see Problems faced.

**By hand, slice 2:**
- Compose config resolved with only Caddy publishing ports (`80/tcp`, `443/tcp`, `443/udp`). Postgres and RabbitMQ publish nothing.
- Node TLS check: TLSv1.3, trusted, subject `62-83-135-66.sslip.io`, issuer Let's Encrypt YE2. The page returns 200 with "Hatch staging is up". HTTP gives a 308 to HTTPS.
- Opened in Brave and in the built-in browser.

## Decisions

In `claude-kit/decisions.md`, dated 2026-12-01:

- Staging on one netcup VPS with Docker Compose, Caddy in front, `sslip.io` until there's a domain
- Root work on the server is mine; `claude` only gets Docker

Still to log, with slice 3: deploy by streaming the working tree over SSH and building on the server.

## Follow-ups

- A `claude-kit/knowledge/infra.md` for the server: address, users, firewall, how to deploy.
- Backups and monitoring before any real customer data.
- CI/CD later: build images in CI, push to a registry, pull on the server.

# 006 Meta simulator: technical

> **Status:** in progress · **Services:** meta-simulator (new, not part of Hatch), whatsapp-connector (config only), staging (config only) · **Started:** 2026-12-05 · **Done:** –
> Business side: [product.md](product.md)

## Summary

A small Spring Boot app, `meta-simulator`, that pretends to be Meta. It runs on its own server, with its own HTTPS address. It answers the Graph API calls the connector makes, and sends signed webhooks to Hatch when a simulated customer types on a phone in its web page. The connector doesn't know it exists. To use it, staging's `.env` points `META_GRAPH_URL` at the simulator and sets `META_APP_SECRET` to the simulator's app secret, the same way it would for a real Meta app. The simulator grows with Hatch: each feature that calls a new Meta endpoint adds it here (replies and statuses in 005, templates in milestone 3).

Why, given 004 already got a real message through Meta's test number without business verification: the test number only reaches five pre-registered phones, every check needs a phone in hand, a second business number for the cross-workspace checks needs more Meta setup, and duplicates, retries and old messages can't be produced on purpose.

## Plan

### Approach

- **A separate app, not part of Hatch.** Like Keycloak, it stands in for something outside Hatch. It lives in `services/meta-simulator` (Maven module, base package `com.hatch.simulator`, port 8090) so it reuses the parent POM, the wrapper and `services/Dockerfile`. No Hatch code references it; only config does.
- **Its own server.** It runs behind its own Caddy (automatic HTTPS, like staging) at an address like `<ip>.sslip.io`, from `infra/simulator/`. Hatch reaches it over the internet exactly as it reaches Meta, and its webhooks reach Hatch at `https://62-83-135-66.sslip.io/webhooks/meta`, the same road as Meta's.
- **Graph API face** (what the connector calls). Same paths, bodies and error shapes as Meta, any version segment accepted (`/v27.0/...`):
  - `GET /{version}/{waba-id}/phone_numbers` → `{"data":[{"id","display_phone_number","verified_name","quality_rating"}],"paging":...}`.
  - `POST /{version}/{waba-id}/subscribed_apps` → `{"success":true}`, and the WABA is marked subscribed.
  - Errors as Meta sends them: no token → 400, code 104. An unknown token → 401, code 190. A token for a different WABA, or an unknown WABA → 400, code 100, subcode 33 ("Unsupported get request. Object with ID ... does not exist").
- **Webhook face** (what Meta sends). When a simulated customer sends a message, the simulator:
  1. builds Meta's payload: `object: whatsapp_business_account`, `entry[].id` = WABA ID, `changes[].value` with `metadata` (display number as digits, phone number ID), `contacts[]` (profile name, `wa_id`) and `messages[]` (`from`, a fresh `wamid.…`, Unix `timestamp`, `type: text`, `text.body`);
  2. serialises it once and signs those exact bytes: `X-Hub-Signature-256: sha256=<hex HMAC-SHA256 with the app secret>`;
  3. POSTs it to the webhook URL, **only if the WABA is subscribed**, as real Meta does (004's gotcha);
  4. records the attempt in a delivery log: time, business, HTTP status or error, payload. Unlike Meta, it says so when nothing was sent because the WABA isn't subscribed.
- **Seeded businesses.** Two WABAs with one number each, fixed in `application.yml` (digit IDs, display numbers in the fictional 555-01xx range, a fake token each): "Sunny Side Bakery" and "Nest Fitness". Fixed IDs matter because the connector stores the phone number ID. Two businesses let us run 004's "another workspace doesn't see it" and "409 taken by another workspace" checks on staging.
- **The page.** Static `index.html`, `app.js` and `styles.css` served by the simulator at `/`: plain JavaScript, no framework, no build step. Two panels:
  - *Meta:* the app (webhook URL, app secret), each business with its WABA ID, phone number ID and token (copy buttons, to paste into Hatch's Settings), whether it's subscribed, and the delivery log.
  - *Phone:* you are a customer (name and number), pick a business number, chat, send.

  The page polls the simulator's own JSON API (`/sim/api/...`) every 2 seconds. It doesn't use WhatsApp's look or logo, and says it isn't Meta.
- **Who can use it.** It's public now, so:
  - The page and `/sim/api/**` need HTTP Basic login: user `hatch`, password `SIMULATOR_PASSWORD`. Spring Security, already used by every Hatch service.
  - The Graph API paths (`/v*/**`) don't: they check the bearer token themselves, like Meta.
  - No CSRF tokens: the page's API only accepts JSON bodies, which a cross-site page can't send without a CORS preflight, and the simulator allows none.
- **Its own app secret.** `SIMULATOR_APP_SECRET`, generated on the simulator's server, shown on its page like Meta's app dashboard shows one. While staging uses the simulator, staging's `META_APP_SECRET` holds that value. Meta's real app secret never leaves staging.
- **State:** in memory for slice 1. Slice 2 moves it to one JSON file on a Docker volume, so subscriptions and chats survive restarts. No database.
- **The one Hatch change.** The connector's `hatch.meta.graph-url` becomes `${META_GRAPH_URL:https://graph.facebook.com}`, and Compose passes `META_GRAPH_URL`. Switching staging between Meta and the simulator is two lines in `~/hatch/.env` (`META_GRAPH_URL`, `META_APP_SECRET`) and a redeploy.
- **Install:** `infra/simulator/` holds a Compose file (the simulator plus Caddy; only Caddy publishes ports), a Caddyfile, and `start.sh`. On the simulator's server, `start.sh` generates the password and app secret into `~/meta-simulator/.env` the first time, then builds and starts. The server needs Docker and free ports 80 and 443.
- Rejected:
  - Meta's test number only: five recipients, a phone for every check, nothing on demand.
  - WireMock or similar stubs: no page to play the customer, no signed webhooks out, and a new dependency.
  - A Node script: outside our stack, test setup and Docker build.
  - Pointing the connector at the simulator per account (a column on `whatsapp_accounts`): test plumbing in production code and a schema change. One URL per environment is enough.
  - A copy of Meta's real app secret on the simulator's server: the secret would leave staging for no gain.
  - Caddy's `basic_auth` instead of Spring Security: it needs a bcrypt hash made by hand at install, and the Graph paths would need carving out of it anyway.

### Changes per service

| Part | Change |
|---|---|
| meta-simulator (new) | Graph endpoints, webhook sender with signing, seeded businesses, delivery log, login, the page and its JSON API |
| whatsapp-connector | `graph-url` reads `META_GRAPH_URL` (config only) |
| infra | Connector gets `META_GRAPH_URL` in `docker-compose.yml`. New `infra/simulator/` (Compose, Caddyfile, `start.sh`, README) |
| services/pom.xml | New module `meta-simulator` |
| docs | `claude-kit/knowledge/meta-simulator.md` and its `CLAUDE.md` stub; CLAUDE.md's Architecture table, layout, packages, ports and commands; connector knowledge (`META_GRAPH_URL`) |

Dependencies for the new module: `spring-boot-starter-webmvc`, `spring-boot-starter-security`, and their test starters. Nothing outside Spring.

### Data

No database. Slice 1 keeps state in memory; slice 2 writes it to one JSON file on a Docker volume.

### Events and APIs

- No events. The simulator isn't on RabbitMQ.
- Graph API (for the connector): `GET /{version}/{waba-id}/phone_numbers`, `POST /{version}/{waba-id}/subscribed_apps`.
- Webhooks out: `POST {SIMULATOR_WEBHOOK_URL}` with `X-Hub-Signature-256`.
- Its own page's API (login needed): `GET /sim/api/state` (app, businesses, messages, delivery log), `POST /sim/api/messages` (a customer sends a text).

### Slices

1. [x] **A pretend customer messages a pretend business, and Hatch gets it.** Done 2026-12-05: a message from the pretend phone was verified by the connector on staging.
   - The module, the two seeded businesses, both Graph endpoints with token checks and Meta's error shapes.
   - The page with login: app and businesses panel, phone, delivery log.
   - Signed webhooks to subscribed WABAs only.
   - `infra/simulator/` to install it; the connector's `META_GRAPH_URL`.
   - Check, once it's installed and staging's `.env` points at it: in Hatch's Settings, connect "Sunny Side Bakery" with the details from the simulator page. A wrong token shows Meta's error. Connecting "Nest Fitness" from a second workspace works, and "Sunny Side Bakery" from that second workspace gives 409. A message from the pretend phone logs `Verified webhook: 1 messages, 0 statuses` in the connector, and the delivery log shows 200.
2. [ ] **Survives restarts, and Meta's awkward behaviour on demand.**
   - State in a JSON file on a volume.
   - "Deliver again" on any message (same `wamid`, a duplicate).
   - Meta-style retries when Hatch doesn't answer 200 (a few attempts with growing gaps, each one in the log).
   - Send a message dated in the past (for the 24-hour window).
   - Image, location and sticker messages in Meta's shapes, for 004's "not supported yet".
   - Check: after a restart, the phone still shows its chats and new messages still arrive without reconnecting. Once 004 slice 3 is in, "deliver again" stores the message once.

Replies, status webhooks (sent, delivered, read, failed) and the 24-hour send rule join the simulator at the start of 005. Templates join in milestone 3.

### Assumptions

- **Numbered 006**, because 005 is already promised to live chat across 004's docs and the knowledge files.
- **I install it** on a server of my own. Claude has no access to that server; it builds the app and the install files.
- **Staging switches by `.env`.** While it uses the simulator, Meta's real webhooks would fail the signature check (different app secret). That's fine: it's one or the other.
- **Text first.** Other message types come in slice 2, and only as payload shapes, not real media files.
- **The fake tokens are in git.** They only open the simulator's pretend businesses, and sending a message needs the page's password.

### Risks

- **Drift from the real Meta.** The simulator proves Hatch works with what we *think* Meta does. Payloads follow Meta's documented samples and the real webhook we saw in 004, and anything important still gets one check against real Meta before its feature is done.
- **Its server's ports 80 and 443** may already be taken. Then put the simulator behind whatever proxy is there instead of our Caddy.
- **A public page that can send signed webhooks to staging.** It's behind a generated password, and the app secret is the simulator's own, so the worst case is fake messages on staging.

## Implementation notes

### Slice 1: a pretend customer messages a pretend business

- **Module `services/meta-simulator`** (`com.hatch.simulator`), packaged by feature:
  - `business/`: `Business` (one WABA with one number, from `application.yml`) and `Businesses` (lookups by token and phone number ID, and which WABAs are subscribed, in memory).
  - `graph/`: `GraphController` answers `GET /{version}/{waba-id}/phone_numbers` and `POST /{version}/{waba-id}/subscribed_apps` for any `v<n>.<n>` version. `GraphException` carries Meta's status, type, code and subcode. `PhoneNumbers` is the answer, with Meta's `quality_rating` and `paging` included.
  - `webhook/`: `WebhookPayload` (Meta's `messages` webhook as records), `WebhookSignature` (HMAC-SHA256 of the exact bytes), `WebhookSender` (serialise once, sign, POST with `X-Hub-Signature-256` and Meta's `facebookexternalua` user agent, only for subscribed WABAs), and `DeliveryLog` (the last 50 `Delivery` records, newest first).
  - `phone/`: `Phone` keeps the pretend customers' messages and hands each to the sender. `CustomerMessage` validates what the page sends: digits-only number (spaces, `+`, dashes stripped), a name, text up to Meta's 4096 characters. `ChatMessage` makes a fresh `wamid.` (random base64) and builds its webhook payload.
  - `page/`: `PageController` (`GET /sim/api/state`, `POST /sim/api/messages`, JSON only) and `PageState`.
  - `security/SecurityConfig`: `/v*/**` open, everything else HTTP Basic as `hatch` with `SIMULATOR_PASSWORD`. No sessions, no CSRF (JSON-only API). It won't start without a password.
  - `ApiExceptionHandler`: Graph refusals in Meta's error JSON; the page's errors as `ProblemDetail`.
- **JSON is snake_case everywhere** (`spring.jackson.property-naming-strategy: SNAKE_CASE`, nulls left out), so the Java records stay camelCase and the wire format matches Meta's.
- **A message lands on the phone only after it's handed to the sender,** so with no app secret the page shows the error instead of a message that looks sent.
- **The page** (`static/index.html`, `app.js`, `styles.css`, no build step):
  - The left side shows the app (webhook URL, app secret behind Show, Copy) and a card per business (WABA ID, phone number ID, token, each with Copy, and a Subscribed pill), then the delivery log with each payload in a `<details>`.
  - The right side is a phone: pick the business, type your name and number, chat. Chips switch between customers who wrote before. Each bubble says whether Hatch got it ("✓ delivered to Hatch", "⚠ Hatch answered 401", "⚠ not delivered").
  - It polls `/sim/api/state` every 2 seconds and redraws a part only when its data changed, so open payloads and scroll positions survive.
- **Seeded businesses:** Sunny Side Bakery (WABA `102030405060701`, number ID `109876543210001`, `+1 555-010-0001`) and Nest Fitness (`102030405060702`, `109876543210002`, `+1 555-010-0002`).
- **Hatch:** the connector's `graph-url` is `${META_GRAPH_URL:https://graph.facebook.com}`, and Compose passes `META_GRAPH_URL` (Meta by default).
- **Install:** `infra/simulator/` has the Compose file (simulator plus Caddy), the Caddyfile, `start.sh` and a README. It was deployed at `https://92-204-167-137.sslip.io` with rootless Podman (see Problems faced). On 2026-12-10 it moved to the staging server, at `https://sim.62-83-135-66.sslip.io`, without a Caddy of its own (decisions.md, 2026-12-10).
- **Differs from the plan:**
  - No `POST /sim/api/customers`: a customer is just the name and number typed on the phone, so sending a message is enough.
  - `services/Dockerfile` names its base images in full, for Podman.
  - It runs on a server I was given access to, so Claude deployed it instead of me installing it.

## Problems faced

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

### 2026-12-05: A fresh Spring context per test doesn't mix with constructor injection
**Problem:** The "not subscribed" test asked for a fresh context (`@DirtiesContext(methodMode = BEFORE_METHOD)`) so no earlier test could have subscribed the gym. It failed with "ApplicationContext has been closed already".
**Why:** JUnit builds the test instance, constructor-injecting `MockMvc` from the cached context, before Spring throws that context away. The test then used a `MockMvc` from a closed context.
**What we did:** Dropped the fresh context. No test in that class subscribes the gym, and a comment says to keep it that way. The state check filters by phone number instead of assuming the message is first.

### 2026-12-05: The simulator's server has Podman, not Docker, and no sudo
**Problem:** The server I was given (`92.204.167.137`, Oracle Linux 9.7) has no Docker, and the user can't sudo. Installing Docker would have meant waiting for root.
**Why:** Oracle Linux ships Podman. Rootless Podman can do everything the simulator needs, with four differences from Docker that each break the install:
- **Short image names** like `caddy:2-alpine` are refused: two registries are configured and `short-name-mode` is `enforcing`, so a script can't pick one.
- **SELinux is enforcing,** so Caddy can't read a bind-mounted Caddyfile unless the mount is relabelled (`:z`).
- **Restarts after a reboot** come from the `podman-restart` user service, which only starts `restart: always` containers, not `unless-stopped`. It also needs linger, or everything stops at logout.
- **Port 80 is closed** at the firewall, which I can't change. Port 443 is open.

**What we did:**
- The base images are named in full (`docker.io/library/...`) in `services/Dockerfile` and the simulator's Compose file. Docker treats both forms as the same image, so staging is unaffected.
- The Caddyfile mount is `:ro,z`, and both containers use `restart: always`.
- `start.sh` uses Docker when it's there, otherwise `podman-compose`. For Podman it turns on linger (allowed without root here) and enables `podman-restart`.
- Rootless Podman can publish 80 and 443 because `ip_unprivileged_port_start` is 80. Caddy gets its certificate through 443 alone (TLS-ALPN).

## Bugs fixed

Log these as they happen, newest last. `/bugfix` adds them for you.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

### 2026-12-05: Typing while a message was on its way merged it into the next one
**Symptom:** On the pretend phone, sending a message and typing the next one straight away sent "Hi! Do you have sourdAre you open late tonight?ough today?". The first message went out fine; the second was the leftovers plus the new text.
**Cause:** `sendMessage` cleared the box only after the simulator answered. Anything typed during the round trip landed in the old text.
**Fix:** The box is cleared as soon as the message is sent, like any chat app. If sending fails, the text goes back in the box, unless something new is already being typed there (`keepUnsent`).
**Test:** none automated: the page is plain JavaScript with no test setup. Checked in the browser by sending two messages back to back: two separate bubbles, both "✓ delivered to Hatch".

### 2026-12-05: Redeploying the simulator with Podman kept the old container
**Symptom:** After the page fix was copied to the server and `start.sh` ran, the containers still said "Up 8 minutes" and served the old page.
**Cause:** podman-compose rebuilt the image but, unlike Docker Compose, doesn't recreate a running container whose image changed.
**Fix:** `start.sh` runs `up -d --build --force-recreate`. Docker Compose accepts the flag too.
**Test:** none automated (deploy script). On the server, both containers were recreated, and the `app.js` inside the running jar has the fix.

## Testing

### Slice 1

- **Automated** (`./mvnw -pl meta-simulator verify`, no Docker needed), 21 tests:
  - `GraphApiTests` (7): lists the number for its own token; any API version; 401 code 190 for an unknown token; 400 code 104 without a token; 400 code 100 subcode 33 for another business's account; Meta's "Unsupported post request" wording for an unknown account; subscribing marks the account subscribed.
  - `CustomerMessageTests` (7), against a fake Hatch (a JDK `HttpServer`):
    - the webhook has Meta's shape field by field (`entry[].id`, `metadata` with digits-only display number, `contacts[]`, `messages[]` with `wamid.` ID and Unix timestamp);
    - the signature is the HMAC of the exact bytes received;
    - every message gets its own `wamid`;
    - nothing is sent for an unsubscribed business, and the log says why;
    - Hatch's 401 is logged;
    - empty text gets a 400;
    - a form post gets 415.
  - `PageLoginTests` (5): Basic challenge without a password; wrong password refused; the page with the password; the app secret only after sign-in; no start without `SIMULATOR_PASSWORD`.
  - `MisconfiguredSimulatorTests` (2): no app secret gives a 500 naming `SIMULATOR_APP_SECRET` and leaves the phone empty; an unreachable Hatch is logged as "Couldn't reach …".
- The connector's 26 tests still pass with `META_GRAPH_URL`.
- **By hand, locally (2026-12-05):**
  - The jar answered the connector's two calls exactly like Meta: data with `quality_rating` and `paging`, `{"success":true}`, and 401 code 190 for a bad token. The page answered 401 without a password.
  - In the browser, with a local stand-in answering 200: both businesses showed with their details, Sunny Side Bakery turned "Subscribed" after `subscribed_apps`, and a message to it showed "✓ delivered to Hatch" with a 200 in the log. A message to the unsubscribed Nest Fitness showed "⚠ not delivered", and the log said why. This found the typing bug above.
- **On the simulator's server (2026-12-05):** `https://92-204-167-137.sslip.io` has a valid Let's Encrypt certificate through 443 alone.
  - The Graph API answers like Meta over HTTPS, and a bad token gets 401 code 190.
  - The page and `/sim/api/state` ask for the password.
  - Both containers are `restart=always`, and `podman-restart` is enabled.
- **Staging (2026-12-05):** deployed with `META_GRAPH_URL` (Meta's address until `.env` says otherwise) and the fully named base images; every part is UP.
- **Staging switched to the simulator (2026-12-05):**
  - The simulator's app secret went from .137's `.env` into staging's `~/hatch/.env` server to server, never through chat, with `META_GRAPH_URL=https://92-204-167-137.sslip.io`.
  - Meta's real app secret stays in that `.env` as a commented line, and the old file is kept as `~/hatch/.env.before-simulator`. The connector was recreated and is UP.
  - The two secrets' SHA-256 prefixes match, and the connector's `META_GRAPH_URL` is the simulator.
  - From the staging host, the simulator's Graph API lists the bakery's number over HTTPS.
  - A webhook signed on .137 with the simulator's secret reached staging through Caddy: 200, and the connector logged `Verified webhook: 1 messages, 0 statuses`. The same body with a forged signature got 401.
- **End to end on staging (2026-12-05):**
  - At 21:18:37 I connected "Sunny Side Bakery" in Hatch's Settings with the details from the simulator's page. The connector looked the number up and subscribed through the simulator, and `whatsapp_accounts` holds `109876543210001 | Sunny Side Bakery | +1 555-010-0001`.
  - At 21:18:55 a message I sent from the pretend phone reached staging, and the connector logged `Verified webhook: 1 messages, 0 statuses`. The simulator logged no warnings.
  - Not run on staging: the wrong-token error, Nest Fitness from a second workspace, and the 409. The connector's `WhatsAppAccountTests` and the simulator's `GraphApiTests` cover them automatically.

## Decisions

Logged in `claude-kit/decisions.md`:

- 2026-12-05: A Meta simulator stands in for Meta when testing, on its own server
- 2026-12-05: The simulator is its own Meta app, with its own app secret

## Follow-ups

- 005: `POST /{phone-number-id}/messages`, replies on the phone, status webhooks, 131047 outside the 24-hour window.
- Milestone 3: `GET /{waba-id}/message_templates`, and approving or rejecting templates from the simulator page.
- The webhook verification handshake (`GET` with `hub.challenge`), like Meta's "Verify and save".
- A deploy script for the simulator's server, like `infra/deploy.mjs`, if installing by hand gets old.

# 001 Project skeleton: technical

> **Status:** done · **Services:** all five, shared-events, frontend, infra · **Started:** 2026-12-01 · **Done:** 2026-12-01
> Business side: [product.md](product.md)

## Summary

Set up the monorepo so every service builds and starts, the gateway routes to all of them, the Angular shell runs against the gateway, and Postgres and RabbitMQ run in Docker Compose. A status page in the shell checks every service's health through the gateway, which proves the whole chain end to end. Login is split out into its own feature (002).

## Plan

### Approach

- **Git repo** at the project root, with a `.gitignore` for build output, `node_modules`, `.env` files and `.claude/settings.local.json`.
- **Maven multi-module** in `services/`: a parent `pom.xml` (Spring Boot 4.2.0 parent, Spring Cloud 2026.0.0 BOM, Java version) plus the Maven wrapper, so Maven doesn't need installing. Modules: `shared-events` and the five services. One command builds everything, and each service still runs on its own.
- **Services generated from start.spring.io** (Boot 4.2.0) so dependency versions line up, then trimmed to our package layout. Every service gets Actuator for health.
- **Gateway:** the reactive Spring Cloud Gateway (WebFlux), because the inbox needs WebSocket routing later. Static routes: `localhost:<port>` locally, service names inside Compose. `/status/<service>` routes go to each service's `/actuator/health`.
- **No service discovery** (no Eureka, no Consul). Five services with fixed addresses don't need it, and it would be another moving part.
- **Infra:** `infra/docker-compose.yml` with one Postgres container holding a separate database and user per service (created by an init script), and RabbitMQ with the management UI. Each service declares the `hatch.events` topic exchange at startup. Declaring is idempotent, so it doesn't matter who starts first.
- **Angular 22 shell** in `frontend/`: standalone components, signals, SCSS with CSS variables for colour tokens and dark mode. No UI library or Tailwind yet; we'll decide that with the first real screen. The dev server proxies `/api` and `/ws` to the gateway.
- Rejected: separate Maven projects per service with no parent (duplicated config, and `shared-events` is harder to consume). Running the services in Docker from day one (slower feedback while coding; that comes in slice 4 for the services I'm not working on).

### Changes per service

| Service | Change |
|---|---|
| gateway | New app on 8080. Routes for every service, `/status/*` health routes, CORS for the dev server. |
| platform-service | New app on 8081. Actuator, Postgres and Flyway, RabbitMQ. |
| whatsapp-connector | New app on 8082. Actuator, Postgres and Flyway, RabbitMQ. |
| flow-engine | New app on 8083. Actuator, Postgres and Flyway, RabbitMQ. |
| inbox-service | New app on 8084. Actuator, Postgres and Flyway, RabbitMQ. |
| shared-events | New plain Java module. Only the package for now, until the first event. |
| frontend | New Angular app. Layout, navigation, placeholder pages, status page. |
| infra | New. Docker Compose for Postgres and RabbitMQ, then a profile that also runs the services. |

### Data

One Postgres instance with the databases `platform`, `connector`, `engine` and `inbox`, each with its own user. No tables yet. The first ones (users) come with 002.

### Events and APIs

No events yet. The `hatch.events` exchange exists.

New endpoints:

- `GET /api/status/{gateway|platform|connector|engine|inbox}` on the gateway: that part's health. `gateway` forwards to the gateway's own `/actuator/health`.

### Slices

1. [x] **Backbone.** Git repo, Maven multi-module with the wrapper, `shared-events` and the five services build. Each service starts on its port, and the gateway's `/status/*` routes return each service's health. *Needs: Java only.* Check: `curl localhost:8080/status/platform` (and the other three) returns `UP`. **Done 2026-12-01 on Java 25.0.5.1.**
2. [x] **Angular shell.** Layout with navigation, dark mode, placeholder pages with the mascot, and a status page with a card per service that polls through the gateway. *Needs: Node 22.22+ or 24.15+.* Check: `npm start`, open `localhost:4200`, five green cards. **Done 2026-12-01 on Angular 22.3 and Node 26.13.**
3. [x] **Postgres and RabbitMQ.** Compose file, one database per service, services connect, Flyway runs, `hatch.events` is declared. Health, and so the status page, includes the database and RabbitMQ. *Needs: Docker.* Check: stop Postgres and the cards go red; start it again and they go green. **Done 2026-12-01 on Docker Desktop 29.10, Postgres 18 and RabbitMQ 4.**
4. [x] **Everything in Compose.** A Dockerfile per service and a Compose profile that runs any service I'm not working on. Commands written into `CLAUDE.md`. Check: `docker compose --profile apps up` brings everything up green, with only the frontend running locally. **Done 2026-12-01.** At close, also checked running one service from my machine while the rest run in Compose (the `host.docker.internal` setup).

### Risks

- ~~Docker isn't installed, and neither is WSL.~~ Resolved 2026-12-01: WSL and Docker Desktop 29.10 installed.
- ~~Node 20 is too old for Angular 22.~~ Resolved 2026-12-01: Node 26.13 installed.
- **OneDrive:** `target/` and `node_modules/` hold thousands of files. Syncing them slows builds and can lock files mid-build.
- ~~Java 25 isn't installed.~~ Resolved 2026-12-01: JDK 25.0.5.1 installed.
- Spring Boot 4.2 and Spring Cloud 2026.0 are recent, so there are fewer examples around.

## Implementation notes

**Where it differs from the plan, and why:**

- Login moved out to its own feature (002), and changed from our own JWT login to Keycloak during this feature (see decisions).
- No CORS config: the dev proxy and, on staging, Caddy serve everything from one origin.
- Health routes are `/api/status/<service>`, not `/status/<service>`, after a reload bug (see Bugs fixed). There's also `/api/status/gateway` for the gateway's own health.
- One parameterized Dockerfile instead of five copies.
- Added `services/run-all.mjs`, a one-command way to run the jars without Docker. It wasn't in the plan; it came from the Windows loopback problem and from not having Docker at first.
- Health fails fast: a 5-second database timeout in the services and a 4-second check timeout in the frontend, after the 30-second hang (see Bugs fixed).

**Key files:** `services/pom.xml`, `services/Dockerfile`, `services/gateway/src/main/resources/application.yml`, `services/*/src/main/java/com/hatch/*/messaging/MessagingConfig.java`, `infra/docker-compose.yml`, `infra/postgres/init/01-databases.sql`, `frontend/src/app/app.*`, `frontend/src/app/status/`, `frontend/src/app/shared/`, `frontend/src/styles.scss`.

**Slice 1 (backbone):**

- `services/pom.xml` is the parent (`hatch-services`): Spring Boot 4.2.0 parent, Spring Cloud 2026.0.0 BOM, `java.version` 25, and version management for `shared-events`.
- Maven wrapper 3.3.4 (script-only), which downloads Maven 3.10.2 on first use.
- Spring Boot 4 renamed some starters: `spring-boot-starter-webmvc` (was `-web`). Tests now come per technology (`-webmvc-test`, `-actuator-test`), and `@AutoConfigureMockMvc` moved to `org.springframework.boot.webmvc.test.autoconfigure`.
- Gateway: `spring-cloud-starter-gateway-server-webflux`, with routes under `spring.cloud.gateway.server.webflux.routes` in `gateway/src/main/resources/application.yml`. Service addresses live in `hatch.services.*`, and the env vars `PLATFORM_URL`, `CONNECTOR_URL`, `ENGINE_URL`, `INBOX_URL` and `INBOX_WEBSOCKET_URL` override them (Compose will use these).
- Every API route from the gateway knowledge file is in place, plus `/status/<service>`, which rewrites to that service's `/actuator/health`.
- Each service: an `*Application` class, `application.yml` with its port, and a health test. The four services already depend on `shared-events` (still empty) to prove the module wiring.
- Changed from the plan: no CORS config. The Angular dev server will proxy to the gateway, so the browser only ever sees one origin.
- Health routes moved from `/status/<service>` to `/api/status/<service>` in slice 2 (see Bugs fixed). A new `gateway-status` route forwards to the gateway's own health.

**Slice 2 (Angular shell):**

- Generated with Angular CLI 22.3 (`--style=scss --ssr=false --ai-config=none`), then trimmed: selector prefix `hatch`, Prettier `printWidth` 1000 so it never wraps lines, and a dev proxy (`proxy.conf.json`) for `/api` and `/ws`.
- Layout (`app.html`/`app.scss`): a left rail like a social app, which becomes a top bar plus bottom tab bar under 760px (`.rail` switches to `display: contents`, and its children take grid areas).
- Design tokens in `styles.scss` as CSS variables. Light is a cool mist background. Dark is deep plum, following the OS until the user picks one; the choice is saved in `localStorage` by `ThemeService`. Yolk is the brand and actions, robin means healthy, ember means down.
- Fonts: Bricolage Grotesque for headings, Figtree for body text, from Google Fonts.
- Shared pieces: `Mascot` (inline SVG with three poses: `hatched`, `egg` that wobbles while waiting, `cracked`) and `Icon` (eight inline SVG icons via `@switch`). No icon library.
- `ComingSoonPage` is one component for all five sections. Its title and text come from route `data`, through `withComponentInputBinding()`.
- Status page (`status/`): `StatusService.check(id)` maps any HTTP failure to `down`. `StatusPage` checks all five on load and every 5 seconds, and clears the interval through `DestroyRef`. The service list (`HATCH_SERVICES`) lives in `status.models.ts`.
- `services/run-all.mjs` starts all five jars with prefixed logs, until Docker Compose takes over in slice 4. `.claude/launch.json` uses it, along with `npm --prefix frontend start`.
- npm 11 blocks package install scripts by default (esbuild, lmdb). Builds and tests work without them, so I didn't approve any.

**Slice 3 (Postgres and RabbitMQ):**

- `infra/docker-compose.yml` (project name `hatch`): `postgres:18-alpine` and `rabbitmq:4-management-alpine`, each with a healthcheck and a named volume. The management UI is at `localhost:15672` (`hatch` / `hatch`). Postgres 18 mounts its volume at `/var/lib/postgresql`, not `.../data`.
- `infra/postgres/init/01-databases.sql` creates the databases `platform`, `connector`, `engine` and `inbox`, each owned by its own user, with `CONNECT` revoked from `PUBLIC`. So "no service reads another service's database" is enforced by Postgres: the `platform` user gets "User does not have CONNECT privilege" on `inbox`.
- The four services gained `spring-boot-starter-data-jpa`, `spring-boot-starter-flyway` (+ `flyway-database-postgresql`), the `postgresql` driver and `spring-boot-starter-rabbitmq`. Config defaults point at Compose; the env vars `DB_HOST`, `DB_PORT`, `DB_USER`, `DB_PASSWORD` and `RABBITMQ_*` override them. `ddl-auto: validate`, `open-in-view: false`, and health `show-components: always`.
- Each service has `messaging/MessagingConfig` declaring the durable topic exchange `hatch.events`. RabbitMQ shows it once the first service connects.
- No Flyway migrations yet. The first tables come with 002.
- Tests use Testcontainers (`TestcontainersConfiguration` with `@ServiceConnection`), on the same images as Compose. `./mvnw verify` now needs Docker running.

**Slice 4 (everything in Compose):**

- Changed from the plan: one parameterized `services/Dockerfile` (`--build-arg SERVICE=<module>`) instead of five near-identical files. Build stage `eclipse-temurin:25-jdk` runs `./mvnw -pl $SERVICE -am package -DskipTests` with a BuildKit cache mount on `~/.m2`, so dependencies download once for all five. Run stage `eclipse-temurin:25-jre`, as non-root user `hatch` (uid 10001), with `-XX:MaxRAMPercentage=75.0`.
- `services/.dockerignore` keeps `target/`, the `CLAUDE.md` stubs and `run-all.mjs` out of the build context.
- `infra/docker-compose.yml` has the five services under the `apps` profile, so plain `up` still starts only Postgres and RabbitMQ. Each service publishes its own port locally, has `mem_limit: 512m`, and waits for healthy Postgres and RabbitMQ. Its database password comes from `<SERVICE>_DB_PASSWORD`, which defaults to the local password, so staging can override it. The gateway's service addresses can be overridden too (`PLATFORM_URL=http://host.docker.internal:8081`) to point at a service running in the IDE.
- Images are about 600 MB each, mostly the shared JRE base layer. The first build of all five took 39 seconds. Each container idles at roughly 170 to 220 MB.
- Readiness checks: Docker accepts connections on published ports before the app inside is ready, so `curl --retry-connrefused` returns too early. Use `--retry-all-errors`.

## Problems faced

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

### 2026-12-01: Java 25 isn't installed

**Problem:** We picked Java 25, but only JDK 8, 17 and 21 are on the machine.
**Why:** It was never installed.
**What we did:** Built and ran slice 1 with `-Djava.version=21` so we could keep moving. The code uses nothing that needs 25. Slice 1 gets run again on 25 once the JDK is installed.

### 2026-12-01: Services wouldn't start inside Claude's shell

**Problem:** Every service failed at startup with `Unable to establish loopback connection` (Tomcat and Netty both). The Maven tests passed, because MockMvc doesn't open real sockets.
**Why:** On Windows, Java NIO's `Selector` opens an internal Unix-domain socket file in the temp folder. Creating it in the Windows Temp folder failed in Claude's command environment. Node servers and a plain Java `ServerSocket` worked fine, so it was only NIO. Separately, the command sandbox has to be off for services to listen on ports at all.
**What we did:** For the check run, pointed `-Djdk.net.unixdomain.tmpdir` at another folder. It's not in the project config, because it's most likely specific to Claude's environment. If it ever happens in my own terminal, set `JAVA_TOOL_OPTIONS=-Djdk.net.unixdomain.tmpdir=<some folder>`.

### 2026-12-01: The principles hook flagged MockMvc assertions as long chains

**Problem:** `perform(...).andExpect(status().isOk()).andExpect(jsonPath(...).value("UP"))` was reported as a 5-call chain.
**Why:** The checker counted every `).call(` on the line, including calls nested inside arguments.
**What we did:** The checker now counts chains per nesting level, so that line is a 3-step chain. Re-ran the good and bad samples to confirm the real long chains are still caught.

### 2026-12-01: The loopback error isn't only Claude's shell

**Problem:** When the desktop app started the services (outside Claude's command sandbox), all five still failed with `Unable to establish loopback connection`.
**Why:** It's this machine's Windows Temp folder: Java can't create its NIO socket file there. That means it can happen in my own terminal or IDE too.
**What we did:** `services/run-all.mjs` passes `-Djdk.net.unixdomain.tmpdir=services/target/sockets`. If a service run from the IDE fails the same way, add that VM option to its run config.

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

### 2026-12-01: Reloading the status page showed the gateway's 404

**Symptom:** Opening `localhost:4200/status` directly showed a Spring "Whitelabel Error Page" instead of the app.
**Cause:** The dev proxy forwarded every path starting with `/status` to the gateway, including the Angular page `/status` itself.
**Fix:** Health routes moved under `/api/status/<service>` with the rest of the API, and the proxy only forwards `/api` and `/ws`. Frontend routes and backend paths can't collide any more.
**Test:** `status-page.spec.ts` asserts the `/api/status/<id>` URLs. Checked by hand: `/status` returns the app (HTTP 200), and all five `/api/status/*` return `UP` through the proxy.

### 2026-12-01: A health check took 30 seconds when Postgres was down

**Symptom:** With Postgres stopped, `/api/status/platform` took 30 seconds to answer 503. The status page polls every 5 seconds, so checks would pile up while the database was down.
**Cause:** Hikari's default `connection-timeout` is 30 seconds. The database health check waits for a connection that never comes.
**Fix:** `spring.datasource.hikari.connection-timeout: 5000` in all four services, so everything fails fast when the database is down, not just health. The frontend also gives each check 4 seconds (`CHECK_TIMEOUT_MS`), then counts it as down.
**Test:** `status-page.spec.ts` "shows a part as not responding when it takes too long to answer" (fake timers). Checked by hand: with Postgres stopped, health answers 503 within about 6 seconds, and the page shows four cracked eggs within one refresh.

### 2026-12-01: run-all.mjs could leave services running with nobody to stop them

**Symptom:** found in the closing review. If a jar was missing (say, inbox-service not built), the script started the services before it, then threw. Those Java processes kept running and held their ports, so the next run failed.
**Cause:** each jar was checked only just before starting that service.
**Fix:** every jar is checked first, and the script stops with one error listing the missing ones before starting anything.
**Test:** by hand. With the inbox-service jar moved away, it printed "No jar for inbox-service…" and started no Java process.

## Testing

**Automated** (`cd services && ./mvnw verify`): 6 tests.

- `GatewayRoutesTests`: sample paths reach the right target, through the same predicates the gateway uses. All five `/api/status/*`, plus one path per API route, the Meta webhook and the inbox WebSocket.
- `<Service>HealthTests` in each of the four services: `/actuator/health` answers `UP`, with `db` and `rabbit` both `UP`, against real Postgres and RabbitMQ from Testcontainers. Docker has to be running.

**By hand, slice 1:** started all five jars, then checked that `/actuator/health` on the gateway and `/status/{platform,connector,engine,inbox}` all return `UP`. Also checked that `/api/flows/anything` reaches platform-service (its 404 comes back through the gateway).

**Frontend** (`cd frontend && npx ng test --watch=false`): 6 tests (Vitest).

- `app.spec.ts`: the rail links to all five sections plus Status, and the theme toggle switches light and dark.
- `status-page.spec.ts`: everything UP gives "Everything's running."; one DOWN gives "1 of 5 parts aren't responding."; a gateway error (502) marks that part as down; no answer within 4 seconds marks it as down.

**By hand, slice 2:** the services through `run-all.mjs` and the dev server, in the built-in browser and in Brave. The status page shows five hatched chicks marked "Running". Checked the dark and light themes, and that the Flows placeholder renders with the mascot. Phone width (375px): top bar plus bottom tab bar, no sideways scroll, two eggs per row. Stopped inbox-service mid-run: within one refresh it showed a cracked egg, "Not responding", and "1 of 5 parts aren't responding."

**By hand, slice 3:** `docker compose up -d --wait` brings both containers up healthy. The four databases exist with their own owners, and the `platform` user is refused on `inbox`. Every service's health shows `db` and `rabbit` `UP`, and RabbitMQ's API shows `hatch.events` as a durable topic exchange. Stopping Postgres gave "4 of 5 parts aren't responding." with four cracked eggs (the gateway has no database). Starting it again gave "Everything's running." within one refresh, with no service restart.

**By hand, slice 4:** `docker compose --profile apps build` built all five images. `up -d` started them next to Postgres and RabbitMQ. With only the Angular dev server running locally, `localhost:4200/api/status/*` returned `UP` for all five, with `db` and `rabbit` `UP` for the four services. Containers used 170 to 220 MB each against their 512 MB limits.

**At close (feature-done):**

- `principles-reviewer` found 4 things to fix plus a bug: route tests that only checked IDs, unnamed booleans in `new TopicExchange(...)`, tests that picked eggs by position, a comment that restated the code, and the `run-all.mjs` bug above. All fixed.
- Re-ran everything: 6 backend tests (Testcontainers), 6 frontend tests, the production build (72 kB transferred), and a clean principles check on 39 files.
- Work on one service: stopped `platform-service` in Compose, ran its jar on my machine, and restarted the gateway with `PLATFORM_URL=http://host.docker.internal:8081`. `/api/status/platform` returned `UP`, with `db` `UP`, through the containerised gateway. Then put everything back.
- The principles hook fires in a real Claude Code session: a probe file with an `else` was flagged straight away and fed back. I deleted the probe.

## Decisions

All in `claude-kit/decisions.md`, dated 2026-12-01:

- Java 25
- Maven multi-module with one parent POM
- No service discovery
- One Postgres container, one database per service
- Reactive Spring Cloud Gateway
- SCSS with design tokens, no UI library yet
- All backend paths the frontend calls start with /api

## Follow-ups

- 002 Login and workspaces: Keycloak in Compose (its own database in the shared Postgres), the gateway as the OAuth2 client with token relay, services as resource servers, and users, workspaces and memberships in platform-service with `@TenantId`. Also remove the old `/api/auth/**` route. See the two Keycloak and tenancy entries in `claude-kit/decisions.md`.
- 003 slice 3: deploy all of this to staging. It reuses the Dockerfile and the `<SERVICE>_DB_PASSWORD` variables. The Postgres init needs to read passwords from the environment.
- Images are about 600 MB each. A smaller base (Alpine JRE or a jlink runtime) can come later if pulls or disk get slow.
- CI: run `./mvnw verify` and `ng test` on every push once the GitHub repo is in regular use.

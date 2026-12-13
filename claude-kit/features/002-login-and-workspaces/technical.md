# 002 Login and workspaces: technical

> **Status:** done · **Services:** gateway, platform-service, all services (resource servers), frontend, infra (Keycloak, Postgres setup), staging · **Started:** 2026-12-01 · **Done:** 2026-12-01
> Business side: [product.md](product.md)

## Summary

Add Keycloak 26.8 (OpenID Connect) to Compose. The gateway becomes the OAuth2 client: it runs the login flow, keeps the tokens in its session, and relays the access token to the services. Every service validates that token as an OAuth2 resource server. platform-service owns users, workspaces and memberships. Workspace-scoped data uses Hibernate's `@TenantId`, and the current workspace travels on every request after the gateway has checked membership. The Angular app signs in, shows who you are and which workspace you're in, can switch workspace, and signs out. All of it also runs on staging.

## Plan

### Approach

- **Keycloak** `quay.io/keycloak/keycloak:26.8.2` in `infra/docker-compose.yml`, with its own `keycloak` database in the shared Postgres. Realm config as code: `infra/keycloak/hatch-realm.json` is imported on first start, with registration on, login by email, and a confidential client `hatch-gateway`. Locally it's on `localhost:8180`.
- **Databases on existing volumes:** the init script only runs on a brand-new Postgres volume, and the local and staging volumes already exist. So a new one-shot `postgres-setup` container runs an idempotent script on every `up`: it creates missing users and databases and sets passwords from env. Services and Keycloak wait for it to finish. The init script goes away, so there's one way to set up databases.
- **Gateway as OAuth2 client** (`spring-boot-starter-security-oauth2-client`):
  - Login endpoints live under `/api/auth`, matching the "everything under /api" decision: `/api/auth/login`, the callback `/api/auth/callback/keycloak`, and `/api/auth/logout` with RP-initiated logout at Keycloak.
  - The session is an HttpOnly cookie, and tokens never reach the browser.
  - CSRF: a cookie token that Angular sends back automatically on mutating requests.
  - `TokenRelay` on the service routes.
  - Unauthenticated API calls get **401**, not a redirect, so the SPA decides when to go to login.
  - `/api/status/*` and `/webhooks/meta` stay public.
  - The old `/api/auth/**` route to platform-service is removed.
- **Services as resource servers** (`spring-boot-starter-security-oauth2-resource-server`). They validate the JWT's signature, issuer and expiry. Keys come from Keycloak's JWKS over the internal network, and the issuer check uses the public URL the browser sees. `/actuator/health` stays public.
- **Users, workspaces, memberships** in platform-service (Flyway `V1`):
  - `users`: `id`, `keycloak_id` (the token's `sub`), `name`, `email`, `created_at`.
  - `workspaces`: `id`, `name`, `created_at`.
  - `workspace_members`: `workspace_id`, `user_id`, `role` (`OWNER`, `MEMBER`).

  `GET /api/me` creates the user and a personal workspace on first call (idempotent), then returns the profile plus the workspaces the user belongs to.
- **Current workspace and the membership check (decided here):**
  1. The SPA sends `X-Workspace-Id` on API calls.
  2. The gateway asks platform-service on an internal endpoint, `GET /internal/memberships?workspace=…`, called with the user's token. The answer is cached for 60 seconds per user and workspace.
  3. If the user isn't a member, the gateway returns 403.
  4. If they are, it forwards the request. Services read the workspace from the header, which only the gateway can reach them with, and Hibernate's `CurrentTenantIdentifierResolver` turns it into the `@TenantId` filter.

  `/internal/**` is never routed from outside.
- **Frontend:**
  - An `AuthService` with signals calls `/api/me` on start. A 401 sends the browser to `/api/auth/login`.
  - The rail shows the user's avatar (initials), name and workspace, with a workspace menu and "Sign out".
  - An HTTP interceptor adds `X-Workspace-Id`.
  - `/status` stays reachable signed out.
- **Staging:**
  - Keycloak is at `https://auth.62-83-135-66.sslip.io` through Caddy, with forwarded headers and its hostname set to that URL.
  - The admin password, client secret and Keycloak database password are generated into `~/hatch/.env`.
  - The gateway uses `server.forward-headers-strategy: framework` so it builds `https://` redirect URLs.
- Rejected: memberships inside the token (Keycloak would need to know about workspaces, and tokens go stale when membership changes); each service checking membership itself (every service would call platform-service); keeping the login endpoints at Spring's defaults `/oauth2/**` and `/login/**` (breaks the "/api only" proxy rule).

### Changes per service

| Part | Change |
|---|---|
| infra | Keycloak service, realm import, `postgres-setup` one-shot replacing the init script, new env vars |
| gateway | OAuth2 client, session, CSRF, `TokenRelay`, 401 for APIs, membership check plus cache, `/api/auth/*`, forwarded headers |
| platform-service | Resource server, Flyway V1 (users, workspaces, members), `/api/me`, `/internal/memberships`, `@TenantId` resolver |
| connector, engine, inbox | Resource server and the `@TenantId` resolver, ready for their first tables |
| frontend | `AuthService`, login redirect, avatar and workspace menu, sign out, `X-Workspace-Id` interceptor, XSRF |
| staging | Keycloak behind Caddy on `auth.` host, secrets in `.env` |

### Data

platform-service `V1__users_and_workspaces.sql`: `users`, `workspaces` and `workspace_members` (primary key `workspace_id, user_id`), with unique `users.keycloak_id`. Keycloak's own tables live in the `keycloak` database, which Keycloak manages itself.

### Events and APIs

No events yet. (`workspace.created` could come later for gamification; noted as a follow-up.)

APIs:

- `GET /api/me`
- `GET /internal/memberships?workspace=<id>`: platform-service only, called by the gateway
- `/api/auth/login`, `/api/auth/callback/keycloak`, `/api/auth/logout`: gateway

### Slices

1. [x] **Keycloak running.** **Done 2026-12-01.** Keycloak in Compose with its own database, created by the new `postgres-setup` step. The `hatch` realm is imported. Check: open `localhost:8180`, register an account in the Hatch realm, see it in the admin console.
2. [x] **Sign in through the gateway.** **Done 2026-12-01.** Gateway OAuth2 client, session, CSRF, token relay, 401 for APIs. platform-service is a resource server with `/api/me` returning name and email from the token (no database yet). Angular redirects to login, then shows my name and a "Sign out". Check: open the app, sign in at Keycloak, land back with my name, sign out, and the back button doesn't get me in. `/status` still works signed out.
3. [x] **Users and workspaces.** **Done 2026-12-01.** Flyway V1. `/api/me` creates the user and a personal workspace on first call and lists the user's workspaces. Check (tests with Testcontainers and mocked JWTs): the first call creates both, the second creates nothing new, and two users get separate workspaces.
4. [x] **Current workspace on every request.** **Done 2026-12-01.** Interceptor, gateway membership check with cache, the `@TenantId` resolver in every service, and a workspace menu in the rail. Check: a tampered `X-Workspace-Id` gets 403; switching workspace changes what `/api/me` reports as current; a test proves a `@TenantId` entity can't be read from another workspace.
5. [x] **Login on staging.** Pulled forward on 2026-12-01, because slices are now checked on the server. **Done 2026-12-01:** I signed up and signed in on staging. Keycloak on `https://auth.62-83-135-66.sslip.io`, secrets in `.env`, forwarded headers. Check: register and sign in on staging over HTTPS; `/status` still public; the Keycloak admin console isn't reachable without the admin password.

### Assumptions

- The membership check lives in the gateway (see Approach). This answers the open question from the Keycloak decision.
- Email and password only for now. Google and Microsoft sign-in need app registrations with them; that's a follow-up.
- Self-registration is on, and email verification is off until there's an email service.
- Keycloak's login page keeps its default look for now. A Hatch theme is a follow-up.
- Roles: owner and member only.
- Local Keycloak admin credentials and the gateway's local client secret are test values in the repo. Staging generates its own into `.env`.

### Risks

- **Issuer and hostname mismatch:** the browser and the containers reach Keycloak at different addresses, but the token's issuer must match what services expect. Plan: Keycloak's hostname is set to the public URL, services fetch keys internally and check the issuer against the public URL.
- **Keycloak memory:** about 0.7 to 1 GB. Staging uses 2 GB of 7.8 GB today, so there's room.
- **CSRF with a cookie session:** every mutating request needs the XSRF header, and Angular only adds it automatically for relative URLs.
- **Realm import runs only on first start.** Later realm changes need the admin console or a re-import. Keep the JSON as the source of truth.
- **The first `postgres-setup` run on the existing staging volume** must create the `keycloak` database and leave the four service databases alone.

## Implementation notes

**Where it differs from the plan, and why:**

- Slice 5 (staging) came before slices 3 and 4, after deciding to run and check every slice on the server instead of my laptop (decisions.md, 2026-12-01).
- The login URL is `/api/auth/login/keycloak`, not `/api/auth/login`: Spring's request resolver needs the registration ID in the path.
- The Keycloak client registration is built by hand, not from discovery. Discovery fails its own issuer check when the gateway reaches Keycloak at a different address than the browser does.
- Only platform-service has the `@TenantId` resolver. The other three services get it with their first workspace-scoped table, instead of untested copies now.
- The membership cache stores confirmed memberships only. Refusals are re-checked every time, so a newly added member doesn't wait a minute.
- Keycloak needed a memory limit; it wasn't in the plan (see Problems faced).

**Key files:**

- Infra: `infra/keycloak/hatch-realm.json`, `infra/postgres/setup.sh`, the Keycloak service in `infra/docker-compose.yml`, its staging override, `infra/staging/Caddyfile` (`auth.` site), and `remote-deploy.sh` (secrets per key).
- Gateway: `security/SecurityConfig`, `security/KeycloakClientConfig`, `security/CsrfCookieWebFilter`, `workspace/WorkspaceMembershipFilter`, `workspace/MembershipClient`, `workspace/MembershipCache`.
- platform-service: `db/migration/V1__users_and_workspaces.sql`, `me/MeService`, `workspace/MembershipController`, `tenancy/WorkspaceTenantResolver`, and `security/SecurityConfig` (in all four services).
- Frontend: `auth/auth.service.ts`, `auth/signed-in.guard.ts`, `workspace/workspace.service.ts`, `workspace/workspace.interceptor.ts`, and the account chip in `app.html`.

**Slice 1 (Keycloak running):**

- `infra/postgres/setup.sh` runs in the one-shot `postgres-setup` container (the `postgres:18-alpine` image, `PGHOST=postgres`). For each of `platform`, `connector`, `engine`, `inbox` and `keycloak` it:
  - creates the role only if missing (`SELECT format(...) WHERE NOT EXISTS … \gexec`),
  - re-applies the password from `<NAME>_DB_PASSWORD`,
  - creates the database only if missing,
  - revokes public access.

  Values go in as psql variables, so they're quoted safely. The four services and Keycloak wait for it with `condition: service_completed_successfully`. `infra/postgres/init/` is gone, and Postgres itself no longer gets the service passwords.
- Keycloak `quay.io/keycloak/keycloak:26.8.2`, `start-dev --import-realm`, listening on 8180 inside and outside (`KC_HTTP_PORT`), so its address differs only by host.
  - `KC_HOSTNAME=http://localhost:8180` with `KC_HOSTNAME_BACKCHANNEL_DYNAMIC=true`: tokens always name the public issuer, while containers get internal endpoints (`http://keycloak:8180/...` for keys and tokens).
  - The healthcheck reads `/health/ready` on management port 9000 over bash's `/dev/tcp`, since the image has no curl.
- `infra/keycloak/hatch-realm.json`:
  - Realm `hatch`: registration on, email as username, brute-force protection, no email verification.
  - Confidential client `hatch-gateway`: code flow only, PKCE S256. The redirect, post-logout and web-origin URLs are built from `${HATCH_APP_URL}`, and the secret is `${GATEWAY_CLIENT_SECRET}`. Compose supplies both, with local defaults.
- `infra/keycloak/README.md` has the local admin login and the local test account.
- The staging override already resets Keycloak's ports, so a deploy before slice 5 can't expose it.

**Slice 2 (sign in through the gateway):**

- **Gateway** (`com.hatch.gateway.security`, `spring-boot-starter-security-oauth2-client`):
  - `KeycloakClientConfig` builds the Keycloak `ClientRegistration` by hand instead of from discovery. Inside Docker, discovery at `http://keycloak:8180` would report the public issuer and fail Spring's issuer check. The browser-facing URLs (`/auth`, end-session) use `hatch.keycloak.public-url`. Back-channel ones (`/token`, `/certs`, `/userinfo`) use `internal-url`. `issuerUri` is the public realm URL, so ID tokens are still validated against it. Values come from `KeycloakProperties` (`hatch.keycloak.*`).
  - `SecurityConfig`:
    - `/api/status/**`, `/webhooks/**` and `/actuator/health` are public; everything else needs a session.
    - Login is at `/api/auth/login/keycloak`, with PKCE added by `OAuth2AuthorizationRequestCustomizers.withPkce()`. The callback is `/api/auth/callback/keycloak`.
    - Without a session, API calls get a plain 401 (`HttpStatusServerEntryPoint`).
    - Logout (`POST /api/auth/logout`) uses `OidcClientInitiatedServerLogoutSuccessHandler`, which ends the Keycloak session and comes back to `{baseUrl}/`.
    - CSRF uses `CookieServerCsrfTokenRepository.withHttpOnlyFalse()` with the plain request handler, so Angular can echo the cookie. Every request except GET and `/webhooks/**` needs the token.
  - `CsrfCookieWebFilter` subscribes to the token so the `XSRF-TOKEN` cookie is written on every response.
  - Routes: `TokenRelay=` on every service route. The Meta webhook moved to its own `connector-webhooks` route without token relay. The old `/api/auth/**` route is gone, and `/api/me` is routed to platform-service.
  - `server.forward-headers-strategy: framework`, for staging behind Caddy.
- **Services** (all four): `spring-boot-starter-security-oauth2-resource-server` and a stateless `security/SecurityConfig` with `/actuator/health` public, everything else needing a valid JWT, and no CSRF (no cookies). `jwk-set-uri` points at the internal Keycloak URL. `issuer-uri` is the public one, so Spring Boot adds the issuer check without fetching discovery.
- **platform-service:** `me/MeController` handles `GET /api/me`, and `me/MeDto.from(Jwt)` maps the token's `sub`, `name` and `email`. No database yet; that's slice 3.
- **Compose:** the gateway and services get `KEYCLOAK_INTERNAL_URL=http://keycloak:8180` and `KEYCLOAK_PUBLIC_URL`. The gateway also gets `GATEWAY_CLIENT_SECRET`.
- **Frontend** (`src/app/auth/`):
  - `AuthService` holds the user in a signal. `loadUser()` calls `/api/me` and resolves to `null` on 401; any other error is passed on. `signIn()` goes to `/api/auth/login/keycloak`. `signOut()` submits a real form POST with `_csrf` from the cookie, so the browser follows the redirect to Keycloak.
  - `signedInGuard` is on the five sections, not `/status`. Signed out, it sends you to login. If Hatch can't be reached, it sends you to `/status` instead of looping through the login page.
  - The rail shows an account chip: yolk avatar with initials, the name, and a sign-out button. On phones it shows just the avatar and the button.
  - New `sign-out` icon.
- **Changed from the plan:** the login URL is `/api/auth/login/keycloak` (Spring's resolver needs the registration ID in the path), not `/api/auth/login`.

**Slice 3 (users and workspaces):**

- `db/migration/V1__users_and_workspaces.sql` in platform-service:
  - `users`: `id`, unique `keycloak_id`, `name`, `email`, `created_at`.
  - `workspaces`: `id`, `name`, `created_at`.
  - `workspace_members`: primary key `(workspace_id, user_id)`, `role` checked to be `OWNER` or `MEMBER`, `joined_at`, plus an index on `user_id`.

  Columns are `varchar` rather than `text`, so Hibernate's `ddl-auto: validate` matches its default String mapping.
- Package by feature:
  - `user/`: `User` and `UserRepository.findByKeycloakId`.
  - `workspace/`: `Workspace`, `WorkspaceMember` with an `@EmbeddedId` record `WorkspaceMemberId`, `Role`, `WorkspaceSummary`, and `WorkspaceMemberRepository.findWorkspacesOf`, a JPQL constructor query ordered by `joined_at` so the personal workspace comes first.
  - `me/`: `SignedInUser.from(Jwt)` keeps the token type out of the service, `MeService` and `MeController`.

  IDs are `UUID.randomUUID()` in factory methods.
- `MeService.me` runs in one transaction:
  1. Find the user by `keycloak_id`, or register them: save the user, create "`<first name>`'s workspace" (falling back to the full name), and save the owner membership.
  2. Refresh the profile from the token. Hibernate only writes if something changed.
  3. Return `MeDto(id, name, email, workspaces)`.
- No `@TenantId` here: users, workspaces and memberships are global by nature, and `/api/me` deliberately lists across workspaces. `@TenantId` arrives with slice 4 for workspace-scoped data.
- The Angular `CurrentUser` model gained `workspaces: WorkspaceSummary[]`.
- `TestcontainersConfiguration` in platform-service is now `public`, so tests in sub-packages can import it.
- Known gap: two first-ever sign-ins at the exact same moment (two tabs) would hit the unique `keycloak_id` and one would fail once. Rare, and a retry works; noted as a follow-up.

**Slice 5 (login on staging), pulled forward:**

- Caddy has a second site, `auth.{$SITE_ADDRESS}`, which proxies to `keycloak:8180`. `/admin*` answers 404 there.
- The staging override runs Keycloak with `start --import-realm`, `KC_PROXY_HEADERS=xforwarded`, `KC_HTTP_ENABLED=true` and `KC_HOSTNAME_ADMIN=http://localhost:8180`. Port 8180 is published on `127.0.0.1` only, so the admin console is reachable through an SSH tunnel and nowhere else.
- `remote-deploy.sh` now adds missing entries to `~/hatch/.env` one key at a time, instead of creating the file once. It generated `KEYCLOAK_DB_PASSWORD`, `KEYCLOAK_ADMIN_PASSWORD` and `GATEWAY_CLIENT_SECRET`, and set `HATCH_APP_URL` and `KEYCLOAK_URL`. Base Compose picks those up for Keycloak's hostname, the realm import, and the gateway's and services' `KEYCLOAK_PUBLIC_URL`.
- `deploy.mjs` also waits for Keycloak: its discovery document over HTTPS has to name `https://auth.62-83-135-66.sslip.io/realms/hatch` as the issuer.
- Keycloak now has `mem_limit: 1536m` (see Problems faced).

**Slice 4 (current workspace on every request):**

- **platform-service:**
  - `workspace/MembershipController` serves `GET /internal/memberships?workspace=<id>` through `MembershipService` and `WorkspaceMemberRepository.findRoleOf(keycloakId, workspaceId)`, a JPQL join from member to user on `keycloak_id`. It returns 200 with the role, or 404. It needs the user's JWT like everything else.
  - `/internal/**` is never routed by the gateway, and Caddy only forwards `/api`, `/ws` and `/webhooks`.
- **Gateway** (`com.hatch.gateway.workspace`):
  - `WorkspaceMembershipFilter` is a `@Component` WebFilter, so WebFlux runs it after Spring Security and it sees the signed-in user.
    - When `X-Workspace-Id` is present on `/api/**` or `/ws/**` (except `/api/me`, `/api/status/**`, `/api/auth/**`), it checks membership: 400 if it isn't a UUID, 403 if the user isn't a member, otherwise the request goes through with the header.
    - On every other path the header is removed, so a service can trust any `X-Workspace-Id` it receives.
    - If platform-service fails, that's an error, never "not a member".
  - `MembershipClient` gets the user's access token from the `ReactiveOAuth2AuthorizedClientManager` that Spring Security registers (the same one `TokenRelay` uses, so expired tokens get refreshed), then calls platform-service with a plain `WebClient`.
  - `MembershipCache` keeps confirmed memberships only, for 60 seconds, per user and workspace. Refusals are asked again every time.
- **platform-service tenancy:**
  - `tenancy/WorkspaceTenantResolver` is a Hibernate `CurrentTenantIdentifierResolver<UUID>`, registered through `HibernatePropertiesCustomizer`. It reads `X-Workspace-Id` from the current request.
  - Without one (`/api/me`, background work) it returns `NO_WORKSPACE` (all zeros). Workspace data then reads as empty, and a write fails the future `workspace_id` foreign key instead of landing in someone else's workspace.
  - Changed from the plan: only platform-service has the resolver for now. The other three get the same class with their first workspace-scoped table (milestone 2). Copying untested code into three services with no tables would be clutter.
- **Frontend** (`src/app/workspace/`):
  - `WorkspaceService` holds the current workspace in a signal, remembered in `localStorage`. `settleFor(workspaces)` keeps the remembered one if the user still belongs to it, or falls back to the personal workspace. `AuthService.loadUser` calls it after `/api/me`.
  - `workspaceInterceptor` adds `X-Workspace-Id` to every `/api/` call.
  - The account chip shows the current workspace under the user's name. Clicking it opens a workspace menu above the chip. On phones the name and workspace are hidden for now.
- **Problems:** in Spring Boot 4, the gateway has no `WebClient.Builder` bean (WebClient's auto-configuration is a separate module), so `MembershipClient` uses `WebClient.builder()`. A second, test-only constructor needed `@Autowired` on the real one.

## Problems faced

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

### 2026-12-01: Keycloak took 1.8 GB on staging

**Problem:** after the first staging deploy with Keycloak, `docker stats` showed it at 1.78 GB, more than all five Hatch services together.
**Why:** Keycloak sizes its Java heap as a percentage of the memory it can see. With no container limit, it sees the whole 7.8 GB server.
**What we did:** `mem_limit: 1536m` on Keycloak in the base Compose file, so it applies locally and on staging. After a redeploy it settled at about 490 MB, and the server dropped from 3.9 GB to 2.6 GB used. Lesson: every JVM container gets a memory limit, as the five services already had.

### 2026-12-01: No WebClient.Builder in the gateway on Spring Boot 4

**Problem:** after adding `MembershipClient`, every gateway context test failed with "No qualifying bean of type WebClient.Builder".
**Why:** Spring Boot 4 split WebClient's auto-configuration into its own module. The gateway starter brings WebFlux but not that module, so there's no shared builder bean.
**What we did:** `WebClient.builder()` directly. The client needs no Boot customisation, so adding a module just for the builder wasn't worth a new dependency.

### 2026-12-01: Couldn't run the end-to-end membership check on my laptop

**Problem:** starting the local Compose stack to try the gateway's membership check with a real token was blocked, in line with "run and check on the server, not my laptop".
**What we did:** the automated tests cover each part separately: the filter with a mocked client, the platform endpoint and query against real Postgres, and the gateway context starting with the real client manager. The full chain, with a real session, real token and real platform-service, gets checked on staging from my own signed-in browser.

### 2026-12-12: Keycloak's default theme setting covers every page, not just sign-in
**Problem:** for the Hatch sign-in theme, we first set `KC_SPI_THEME__DEFAULT=hatch` so staging would pick it up without the admin console. A local test Keycloak then answered 500 on the account console ("Failed to find ACCOUNT theme hatch").
**Why:** the default theme applies to every theme type (login, account, admin, email), and `hatch` only has a login part.
**What we did:** we set the theme on the realm instead (`"loginTheme": "hatch"` in `hatch-realm.json`), which only affects sign-in. A realm that already exists, like staging's, needs it set once in the admin console (`infra/keycloak/README.md`).
Staging took three tries:
- In Brave, the admin console looped after sign-in. Keycloak logged "Invalid refresh token" every 2–3 seconds, because Brave's Shields block the session between `localhost:8180` and the public sign-in address. Chrome works.
- The theme was then saved on the `master` realm, which the console opens on, instead of `hatch`.
- In the end, at Ahmad's OK, it was set straight in Keycloak's database (`UPDATE realm SET login_theme = 'hatch' WHERE name = 'hatch'`), followed by a restart of Keycloak, since it caches realms. Checked on staging: the page loads the `hatch` CSS and wording, and the app stays up.

### 2026-12-12: A changed sign-in theme was still served old
**Problem:** after the theme's proportions were reworked and deployed, staging kept serving the first `hatch.css`, even after Keycloak was restarted. Fetched straight from Keycloak it was new; through Caddy it was old, even with a cache-busting query.
**Why:** two caches. Keycloak keeps gzipped copies of theme files inside its container, and a restart keeps them. Caddy's proxy asks for gzip, so it got the stale copy. Keycloak also tells browsers to keep theme files for 30 days, under `/resources/<Keycloak version>/`, which doesn't change when our theme does.
**What we did:**
- `remote-deploy.sh` hashes `infra/keycloak/themes` and recreates Keycloak only when the hash changes, which clears the gzip copies.
- Caddy answers the theme's files with `no-cache` (`path_regexp`: Caddy's `path` matcher doesn't take a `*` in the middle).
- Checked: a redeploy with a changed theme recreated Keycloak and served the new CSS, and an unchanged theme leaves Keycloak running.

## Bugs fixed

Log these as they happen, newest last. `/bugfix` adds them for you.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

### 2026-12-01: A test could pass while checking the wrong request

**Symptom:** found in the closing review. `removesTheHeaderWhereNoWorkspaceIsChecked` looped over three paths but never reset the captured request between them. If the filter had stopped forwarding `/api/status/platform` or `/webhooks/meta`, the test would have read the previous path's request and still passed.
**Cause:** one test checking three cases with shared state.
**Fix:** a `@ParameterizedTest` with one case per path. Each case starts fresh and also asserts that something was forwarded at all.
**Test:** the parameterised test itself (3 cases).

### 2026-12-01: The sign-in guard threw errors away

**Symptom:** found in the closing review. When `/api/me` failed for a reason other than "signed out", the guard showed `/status` but dropped the error, so nothing in the console said why.
**Cause:** `.catch(() => undefined)`, and the guard then told `undefined` (failed) apart from `null` (signed out).
**Fix:** a `try/catch` that logs "Loading /api/me failed" with the error, then shows `/status`.
**Test:** `auth.spec.ts`, "shows the status page when Hatch cannot be reached…", now also checks that the error is logged.

### 2026-12-12: An ended Keycloak login left the app stuck on the status page

**Symptom:** found on 012 slice 3's staging check (logged there under Problems faced). Every page of Hatch went to the status page, with no way to sign in. `/api/me` answered 500 with `ClientAuthorizationException: [invalid_grant] Token is not active`. Earlier checks had blamed this on "a deploy signs you out".
**Cause:** the user's Keycloak login had ended, but the gateway's session lived on: it's in memory, the gateway isn't restarted by deploys that don't change it, and every request keeps it alive, even the status page's checks. Refreshing the token then failed. Spring turned that into a 500. With the tokens dropped, every later call became a 302 to Keycloak, which a `fetch` can't follow. Neither is the 401 the app's guard reads as "signed out", so it showed the status page.
**Fix:** `EndedLoginFilter` (gateway, `security/`, order 0: inside Spring Security's filters and around `WorkspaceMembershipFilter`). On a `ClientAuthorizationException` it ends the gateway session and answers 401, so the app sends the user to sign in. Deployed. On staging, after the gateway restart, `/flows` went through Keycloak and came back signed in by itself.
**Test:** `EndedLoginTests`, with a stand-in Keycloak that refuses every refresh. `answers401WhenKeycloakRefusesToRefreshTheToken` failed with "expected 401 but was 500", and `answers401WhenTheSessionHasNoTokensLeft` with "but was 302". Both pass now, with all 23 gateway tests. The ended-Keycloak path itself wasn't recreated on staging: that needs the Keycloak admin console.

## Testing

**By hand, slice 1:**

- `docker compose --profile apps up -d --wait` on the existing local volume: `postgres-setup` exited 0 with all five databases ready (`keycloak` was new; the other four were left alone). Keycloak was healthy 26 seconds later, and the running services weren't disturbed.
- Discovery from the host and from a container on the Compose network both report issuer `http://localhost:8180/realms/hatch`. Inside the network, the JWKS and token endpoints are `http://keycloak:8180/...`.
- Admin API: the `hatch-gateway` redirect URI resolved to `http://localhost:4200/api/auth/callback/keycloak`, the post-logout URI to `http://localhost:4200/*`, the secret to its local default, and PKCE is S256. The realm has registration on, email as username and brute-force protection.
- `keycloak` database owned by `keycloak`, with Keycloak connected.
- Registered `demo@hatch.test` on the Hatch sign-up page in the browser. Landed signed in on the account page, and the admin API shows the user enabled.

**Automated, slice 2:**

- Gateway `LoginTests` (5):
  - an API call without a session gets 401,
  - `/api/status/gateway` stays public (200),
  - `/api/auth/login/keycloak` redirects to Keycloak's authorize URL with `client_id=hatch-gateway`, `code_challenge_method=S256` and our callback,
  - logout without a CSRF token gets 403,
  - every response sets an `XSRF-TOKEN` cookie.
- platform-service `MeControllerTests` (`@WebMvcTest` with mocked JWTs): `/api/me` returns ID, name and email from the token; no token gets 401. The health tests still pass with security on.
- Frontend `auth.spec.ts`:
  - the guard lets a signed-in user in and remembers them,
  - a 401 sends you to sign in,
  - a 503 shows `/status` without trying to sign in,
  - avatar initials.

  `app.spec.ts` now provides HttpClient.
- Totals: 13 backend and 10 frontend tests pass, the build works (73 kB transferred), and the principles check is clean on 55 files. The hook caught five long `WebTestClient` chains in the first version of `LoginTests`; I split them into a small `send()` helper.

**By hand, slice 2** (everything in Compose, Angular dev server, built-in browser):

- Through the dev server: `/api/status/*` 200, `/api/me` 401, and `/api/auth/login/keycloak` redirects to Keycloak.
- Opened `/dashboard`. The Keycloak session left over from registering (single sign-on) signed me straight in. Dashboard showed the "DO · Demo Owner" chip.
- Sign out: gateway logout, then Keycloak's end-session, back to the app, and the guard sent me to Keycloak's sign-in form. The back button reloaded the app and went straight back to sign-in.
- Signed in through the form with the test account and landed on `/dashboard` as Demo Owner. `/api/me` returned the Keycloak user ID from slice 1. The only cookie JavaScript can see is `XSRF-TOKEN`, so the session cookie is HttpOnly and tokens never reach the browser.

**Automated, slice 3:**

- `MeServiceTests` (Testcontainers Postgres, real Flyway V1, rolled back after each test):
  - the first sign-in creates the user and "Demo's workspace" with role `OWNER`,
  - a second sign-in returns the same user and workspaces, with one user and one workspace in the database,
  - two users get separate workspaces,
  - a changed name or email in Keycloak is picked up on the next sign-in,
  - with no first name, the workspace is named after the full name.
- `MeControllerTests`:
  - the token's `sub`, `name`, `given_name` and `email` reach the service as a `SignedInUser`,
  - the JSON includes `workspaces[0].name` and `role`,
  - no token gets 401.
- Totals: 19 backend and 10 frontend tests pass, and the principles check is clean on 68 files.

**By hand, slices 2, 3 and 5 on staging** (my laptop only ran the tests):

- `node infra/deploy.mjs` brought everything up, including Keycloak, in 170 seconds. The first start in production mode takes about a minute and a half because Keycloak builds itself.
- Keycloak admin API, through the server's loopback with the generated admin password: the `hatch-gateway` redirect URI is `https://62-83-135-66.sslip.io/api/auth/callback/keycloak`, the post-logout URI `https://62-83-135-66.sslip.io/*`, and the client secret matches `.env`.
- Flyway applied `1 users and workspaces`, and `users`, `workspaces` and `workspace_members` exist in `platform`.
- From outside:
  - `/api/me` gets 401 and `/api/status/platform` gets 200.
  - `/api/auth/login/keycloak` redirects to `https://auth.62-83-135-66.sslip.io/realms/hatch/…`, and the sign-in page answers 200 over HTTPS.
  - `/admin` on the auth host gets 404, and port 8180 isn't reachable.
- First real sign-up on staging (mine, 2026-12-01 20:59): Keycloak's registration page over HTTPS, then back to the Dashboard. The staging database then held exactly one user and one workspace, "Ahmad's workspace", with me as `OWNER`, created by the first `/api/me` call. No errors in the platform-service logs.
**Automated, slice 4:**

- Gateway `WorkspaceMembershipFilterTests` (7, no Spring context):
  - a member goes through with the header kept,
  - a non-member gets 403 and nothing is forwarded,
  - a non-UUID gets 400 without asking platform,
  - platform is asked once per user and workspace, then again after 61 seconds,
  - the header is removed on `/api/me`, `/api/status/*` and `/webhooks/meta`,
  - requests without the header are left alone,
  - a failing platform is an error, not a 403.
- platform-service:
  - `MembershipTests` (Testcontainers): the owner of a personal workspace is found; someone else's workspace and a made-up one aren't.
  - `MembershipControllerTests`: 200 with the role, 404 for non-members, 401 without a token.
  - `WorkspaceTenancyTests`, with a test-only `@TenantId` entity and table (`V900`, test resources only):
    - each workspace sees only its own rows,
    - new rows get the current workspace,
    - `findById` across workspaces returns nothing, so Hibernate filters loads by ID too, not just queries,
    - outside a workspace request no workspace data shows.
- Frontend `workspace.spec.ts`:
  - starts in the personal workspace,
  - keeps a remembered workspace the user still belongs to,
  - falls back when it's not theirs,
  - sends the header on `/api/` calls only.
- Totals: 36 backend and 15 frontend tests pass, the principles check is clean on 83 files, and the build has no budget warnings.

**By hand, slice 4 on staging:**

- From outside, signed out:
  - `/api/flows` with an `X-Workspace-Id` gets 401 before any check.
  - `/api/status/platform` with a junk header gets 200, because the header is dropped there.
  - `/internal/memberships` never reaches the gateway (Caddy serves the app).
- The test-only `V900` migration isn't on the server; only `V1` ran.
- End to end with my own signed-in session, a real Keycloak token and the real platform-service: three `fetch('/api/flows')` calls from the browser console returned `[404, 403, 400]`.
  - My own workspace (from `localStorage`) passed the membership check and reached platform-service (404, because there's no flows endpoint yet).
  - A random workspace got 403.
  - A non-UUID got 400.

- Not confirmed on staging: that the workspace name shows in the rail and that sign-out lands on the sign-in page. Both are covered by tests, sign-out was checked locally in slice 2, and Keycloak's post-logout URL on staging is confirmed as `https://62-83-135-66.sslip.io/*`.

**At close (feature-done):**

- `principles-reviewer` found 13 things to fix and one test bug. All fixed:
  - Names that needed a comment: `MeService.me` became `findOrRegister`, `WorkspaceService.settleFor` became `selectRememberedOrPersonal`, and the filter's `CHECKED` became `WORKSPACE_SCOPED`.
  - Same words everywhere: the TypeScript `CurrentUser` became `Me`, matching `MeDto` and `/api/me`.
  - `auth/` and `workspace/` no longer depend on each other: `WorkspaceSummary` moved to `workspace/workspace.models.ts`.
  - The workspace menu moved out of the app shell into its own `WorkspaceMenu` component, which also flattened a template that was three blocks deep.
  - The sign-in guard moved onto one parent route, so new sections are protected by default.
  - The guard now logs errors instead of dropping them.
  - `isSameCodeAs(NOT_FOUND)` instead of a bare `404`.
  - Tests: the cache test is split in two, the per-path test is parameterised, and the initials tests have their own `describe`.
- New `app.routes.spec.ts`: `/status` opens without asking who is signed in, and each of the five sections does ask. Navigation is asynchronous, so the test waits with `vi.waitFor` (my first version checked too early and failed).
- Final totals: 39 backend tests (gateway 17, platform-service 19, the other three services 1 each) and 22 frontend tests pass, the build works (74 kB transferred), and the principles check is clean on 86 files.

## Decisions

In `claude-kit/decisions.md`, dated 2026-12-01:

- Hatch runs and gets checked on the staging server, not my laptop
- Keycloak for login, with the gateway as the OAuth2 client
- Multi-tenancy with a shared database and Hibernate `@TenantId`
- The membership check lives in the gateway, with a short cache
- Login endpoints under `/api/auth`
- Databases created by an idempotent `postgres-setup` step instead of a first-start init script

## Follow-ups

- Invite team members by email (needs an email service).
- Google and Microsoft sign-in.
- A Hatch theme for Keycloak's login page.
- A `workspace.created` event for gamification ("Welcome to your nest" badge).
- Handle two simultaneous first sign-ins for the same user (unique `keycloak_id` race): retry the lookup after a unique-key failure.
- Mark the gateway's session cookie `Secure` on staging.
- Add the `@TenantId` resolver to whatsapp-connector, flow-engine and inbox-service with their first workspace-scoped tables (copy platform-service's `tenancy/WorkspaceTenantResolver`).
- `/ws/inbox` needs the workspace as a query parameter (browsers can't set headers on a WebSocket), checked like the header.
- Show the current workspace and switcher on phones too (hidden there for now).
- Remember the workspace per user in `localStorage`, so two people sharing a browser don't overwrite each other's choice. It's already safe: a remembered workspace is only kept if the signed-in user belongs to it.

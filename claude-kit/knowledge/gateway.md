# gateway

> **Status:** routes, health checks (001), Keycloak login, token relay and workspace check (002), the inbox WebSocket with its workspace check (005), live on staging · **Base package:** `com.hatch.gateway` · **Port:** 8080
> Loaded automatically when working in `services/gateway/`. Keep it short and true. Run `/sync-knowledge gateway` if it drifts from the code.

## What it does

The single front door. The Angular app and Meta's webhooks only ever talk to the gateway. It routes each request to the right service. From 002, it also logs users in through Keycloak and passes their access token on. Built on the reactive Spring Cloud Gateway (WebFlux).

## What it owns

No database. From 002, each user's login session, which holds their tokens.

## Talks to

**Routes** (`src/main/resources/application.yml`). Service addresses live in `hatch.services.*`, and the env vars `PLATFORM_URL`, `CONNECTOR_URL`, `ENGINE_URL`, `INBOX_URL` and `INBOX_WEBSOCKET_URL` override them.

| Path | Goes to | Login needed (from 002) |
|---|---|---|
| `/api/status/{gateway,platform,connector,engine,inbox}` | that part's `/actuator/health` | no |
| `/api/workspaces/**`, `/api/invites/**` (017), `/api/flows/**`, `/api/progress/**`, `/api/activity/**` | platform-service | yes |
| `/api/whatsapp/**`, `/api/templates/**` | whatsapp-connector | yes |
| `/api/connections/**`, `/api/runs/**` | flow-engine | yes |
| `/api/inbox/**`, `/ws/inbox` | inbox-service | yes |
| `/webhooks/meta` | whatsapp-connector | no (the connector checks Meta's signature) |

The gateway answers `/api/auth/**` itself (login, callback, logout). `/api/me` goes to platform-service. Service routes carry `TokenRelay=`. The Meta webhook has its own route without it.

**Calls out to:** Keycloak, for tokens, keys and user info, at `hatch.keycloak.internal-url`.

## Login (002)

- OAuth2 client using the authorization code flow with PKCE against Keycloak (`security/SecurityConfig`, `security/KeycloakClientConfig`). Tokens stay in the gateway's session. The browser gets an HttpOnly session cookie and an `XSRF-TOKEN` cookie, nothing else.
- `GET /api/auth/login/keycloak` starts login; Keycloak returns to `/api/auth/callback/keycloak`. `POST /api/auth/logout` (with CSRF) also ends the Keycloak session.
- API calls without a session get 401, never a redirect. So do calls whose Keycloak login has ended: `EndedLoginFilter` ends the gateway session on a failed token refresh (002, Bugs fixed, 2026-12-12).
- The Keycloak registration is built by hand: browser URLs come from `hatch.keycloak.public-url`, back-channel URLs from `internal-url`, and the issuer is always the public URL.
- **Workspace check** (`workspace/WorkspaceMembershipFilter`): `X-Workspace-Id` on `/api/**` or `/ws/**` (except `/api/me`, `/api/status/**`, `/api/auth/**`) is checked against platform-service's `/internal/memberships`, using the user's token. The result is 400 for a non-UUID, 403 for a non-member, or forward. Confirmed memberships are cached for 60 seconds. Everywhere else the header is removed, so services can trust it. On `/ws/**`, where browsers can't set headers, `?workspace=<id>` becomes `X-Workspace-Id` first and goes through the same check (a header the client did send wins); elsewhere the parameter is ignored (005).
- **WebSocket login:** `TokenRelay` works on the `/ws/inbox` handshake as on any route. What stops another site opening a signed-in socket is the session cookie's `SameSite=Lax` (decisions.md, 2026-12-07): keep it.

## Key rules

- Only the gateway has a public port.
- No business logic here: routing, login and token relay only.
- Every backend path the frontend calls starts with `/api` (or `/ws` for WebSockets), so it never collides with an Angular route.

## Gotchas

- WebSocket routes (`/ws/inbox`) need their own route with a `ws://` target.
- Meta's webhook route must stay outside login, or Meta's verification call fails.
- `/api/status/gateway` uses `forward:` plus `SetPath`, because the gateway's own health isn't behind another service.
- The `HV000271 ... @Valid on a container` warnings at startup come from Spring Cloud Gateway itself. Ignore them.
- Spring only writes the `XSRF-TOKEN` cookie when something reads the token. `CsrfCookieWebFilter` does that on every request. Without it, the first POST from the app fails with 403.
- The gateway rewrites `Host`, so a service behind it can't use Spring's same-origin WebSocket check: every browser would look cross-origin.
- No `WebClient.Builder` bean exists here (Spring Boot 4 moved it to a module we don't use). Use `WebClient.builder()`.
- Docker's DNS answers with a 10-minute TTL, and Reactor Netty caches it that long, so after a redeploy the gateway kept calling services' old addresses. `DnsConfig` caps the cache at 5 seconds. Any new `HttpClient` or `WebClient` that calls a service should go through `DnsConfig.withShortDnsCache` (003, Bugs fixed).
- Don't switch the Keycloak client back to `issuer-uri` discovery: inside Docker it would fail its own issuer check (see `KeycloakClientConfig`).
- The gateway's session can outlive the Keycloak login behind it: sessions live in memory, any request keeps one alive (status checks included), and deploys don't restart an unchanged gateway. A failed refresh is a `ClientAuthorizationException`, and later calls a `ClientAuthorizationRequiredException` that Spring answers with a redirect. Keep `EndedLoginFilter` inside Spring Security's filters, or that redirect wins (002, Bugs fixed).
- On this Windows machine, startup can fail with `Unable to establish loopback connection`. Fix it with `-Djdk.net.unixdomain.tmpdir` (see Commands in `CLAUDE.md`).

## Open questions

- Rate limiting: needed for the FYP, or later?
- Sessions live in memory for now, which is fine with one gateway instance.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): routes and health checks.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): Keycloak login (OAuth2 client, session, CSRF), token relay, and the `X-Workspace-Id` membership check.
- [004-connect-and-receive](../features/004-connect-and-receive/technical.md): no code change. A test proves `/webhooks/meta` gets through without login or CSRF.
- [005-live-chat-and-replies](../features/005-live-chat-and-replies/technical.md): `?workspace=` on `/ws/**` (slice 4); `DnsConfig`, the 5-second DNS cache (003's bug, found in slice 1).
- [017-team-members](../features/017-team-members/technical.md): `/api/invites/**` on the `platform-api` route. No filter change: invite calls carry the user's own workspace header, which passes the check, and platform-service ignores it there.

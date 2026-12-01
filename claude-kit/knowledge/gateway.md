# gateway

> **Status:** routes and health checks running (001), login comes with 002 · **Base package:** `com.hatch.gateway` · **Port:** 8080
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
| `/api/workspaces/**`, `/api/flows/**`, `/api/progress/**`, `/api/activity/**` | platform-service | yes |
| `/api/whatsapp/**`, `/api/templates/**` | whatsapp-connector | yes |
| `/api/connections/**`, `/api/runs/**` | flow-engine | yes |
| `/api/inbox/**`, `/ws/inbox` | inbox-service | yes |
| `/webhooks/meta` | whatsapp-connector | no (the connector checks Meta's signature) |

`/api/auth/**` is still routed to platform-service from the original plan. Remove it in 002, since Keycloak handles login.

**Calls out to:** Keycloak, from 002.

## Login (planned for 002)

- OAuth2 client using the authorization code flow against Keycloak (Spring Security `oauth2Login`). Tokens stay in the gateway's session. The browser gets an HttpOnly session cookie and nothing else.
- The `TokenRelay` filter passes the access token to services, which validate it as OAuth2 resource servers.
- The current workspace arrives as `X-Workspace-Id`. Where the membership check happens gets decided in 002.
- Logout ends both the gateway session and the Keycloak session.

## Key rules

- Only the gateway has a public port.
- No business logic here: routing, login and token relay only.
- Every backend path the frontend calls starts with `/api` (or `/ws` for WebSockets), so it never collides with an Angular route.

## Gotchas

- WebSocket routes (`/ws/inbox`) need their own route with a `ws://` target.
- Meta's webhook route must stay outside login, or Meta's verification call fails.
- `/api/status/gateway` uses `forward:` plus `SetPath`, because the gateway's own health isn't behind another service.
- The `HV000271 ... @Valid on a container` warnings at startup come from Spring Cloud Gateway itself. Ignore them.
- On this Windows machine, startup can fail with `Unable to establish loopback connection`. Fix it with `-Djdk.net.unixdomain.tmpdir` (see Commands in `CLAUDE.md`).

## Open questions

- Rate limiting: needed for the FYP, or later?
- Sessions live in memory for now, which is fine with one gateway instance.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): routes and health checks.

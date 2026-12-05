# whatsapp-connector

> **Status:** running on staging with its database, RabbitMQ and Keycloak token checks · **Base package:** `com.hatch.connector` · **Port:** 8082 · **Database:** `connector`
> Loaded automatically when working in `services/whatsapp-connector/`. Keep it short and true. Run `/sync-knowledge whatsapp-connector` if it drifts from the code.

## What it does

The only service that talks to Meta. It receives Meta's webhooks, turns them into our events, sends messages and templates out, and keeps templates in sync. Keep it thin: it translates between Meta and Hatch and holds no business logic about flows or chats.

## What it owns

- The `connector` database and its Postgres user. No other service's user can connect to it.
- `whatsapp_accounts`: WABA ID, phone number ID, display number, and the encrypted access token
- `templates`: synced copies of the customer's Meta templates, with their approval status
- `processed_messages`: IDs (`wamid`) of incoming messages already published, for dedupe. Not workspace-scoped. Statuses (005) need their own key, because one message gets several statuses under the same `wamid`.
- The time of each contact's last incoming message, for the 24-hour window

## Talks to

**Listens to:** `message.send`.

**Publishes:** `message.received`, `message.sent` (Meta accepted it, includes the `wamid`), `message.status` (delivered, read, failed with reason), `account.connected`.

**REST endpoints (planned):**

- `/webhooks/meta` (built in 004): `GET` answers Meta's verification. `POST` checks the signature, then publishes each incoming message as `message.received` for the workspace that owns the number (statuses are counted and ignored until 005). Open in security config; the signature is the check.
- `/api/whatsapp/accounts`: connect, list and disconnect numbers
- `/api/templates`: list templates, sync now

**Calls out to:** Meta Graph API. Sending is `POST /{phone-number-id}/messages`. Templates come from `GET /{waba-id}/message_templates`.

## Key rules

- **Verify every webhook.** Check `X-Hub-Signature-256` (HMAC-SHA256 of the raw body with the app secret) before anything else. Use the raw bytes, not re-serialised JSON.
- **Webhook verification (`GET`):** return `hub.challenge` when `hub.verify_token` matches ours.
- **Answer fast.** Meta retries when we're slow or fail. The webhook's work is a lookup, an insert and a publish per message, done before answering, which takes milliseconds. Anything slower goes after the answer.
- **Dedupe** by `wamid`, insert-first (`ON CONFLICT DO NOTHING`), in one transaction with the publish. If publishing fails, the mark rolls back and Meta's retry gets through.
- **Whose message is it:** webhooks have no workspace, so `NumberOwners` finds it from `phone_number_id` with the repository's `findWorkspaceIdAcrossWorkspaces`. It's native SQL because Hibernate's `@TenantId` filter skips native queries, and it's the only read that crosses workspaces. A number no workspace connected is logged and dropped.
- **24-hour window:** this is the last line of defence. Refuse free-form sends outside the window and publish `message.status` failed with a clear reason.
- Keep the Graph API version in one config property.
- The Graph API's address is `META_GRAPH_URL` (`hatch.meta.graph-url`), Meta's by default. An environment that uses the [Meta simulator](meta-simulator.md) points it there and sets `META_APP_SECRET` to the simulator's app secret. Never special-case the simulator in code.
- `META_APP_SECRET` and `META_VERIFY_TOKEN` (`hatch.meta.*`) have no defaults. While one is empty, webhook calls fail with an error naming it. Never add a default: it would let anyone sign webhooks.
- Retry with backoff on throttling and 5xx errors. Never retry 4xx validation errors.
- Never log access tokens. Log message content at debug level only.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

- One webhook `POST` can carry several items. They sit in `entry[].changes[].value`, as either `messages[]` (incoming) or `statuses[]` (updates).
- Duplicates and out-of-order delivery happen. `read` can arrive before `delivered`, so statuses only ever move forward.
- Phone numbers arrive in international format without the `+`.
- Temporary access tokens from the Meta developer dashboard expire after about 24 hours. Use a System User token for anything that should keep working.
- Meta's test phone number can only message a few recipient numbers you've verified in the dashboard.
- Local development needs a public HTTPS URL for the webhook. Use ngrok or cloudflared.
- Real webhooks need three things in Meta, and each one fails silently: the app is **published** (unpublished apps only get the dashboard's test webhooks), `messages` is ticked in the app's webhook fields, and the app is **subscribed to the WABA** (`POST /{WABA_ID}/subscribed_apps`). Meta's Step 1 "Check test webhooks" panel shows events Meta created even when it never sent them.
- A Meta "test app" (a copy of the main app) has its own app secret and can't be published. Use the main app.
- Templates have a category (marketing, utility, authentication) and a status (`APPROVED`, `PENDING`, `REJECTED`, `PAUSED`, `DISABLED`). Only `APPROVED` ones can be sent.
- Interactive messages allow at most 3 reply buttons. List messages allow up to 10 rows.
- Incoming media arrives as a media ID. You download it with the access token, and the download URL expires.

## Open questions

- Onboarding: start with manually pasting a token and IDs. Meta's Embedded Signup is a nice-to-have later, since it needs app review.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `connector` database, RabbitMQ and health. No tables yet.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): resource server: every request needs a valid Keycloak token (health stays public).
- [004-connect-and-receive](../features/004-connect-and-receive/technical.md): the webhook (slice 1), connecting a number with its token encrypted (slice 2), `message.received` with dedupe and the owner lookup (slice 3).
- [006-meta-simulator](../features/006-meta-simulator/technical.md): the Graph API's address comes from `META_GRAPH_URL`.

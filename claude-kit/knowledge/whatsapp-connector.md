# whatsapp-connector

> **Status:** on staging: connects numbers (token encrypted), verifies Meta's webhooks and publishes `message.received` (004); sends text replies, turns Meta's statuses into `message.status`, and keeps each customer's 24-hour window (005); syncs templates from Meta and follows their status webhooks (007); sends approved templates, without the window check, and passes a quick-reply tap on as a customer message (008); sends bots' buttons and lists as interactive messages and passes taps on with their choice (011) · **Base package:** `com.hatch.connector` · **Port:** 8082 · **Database:** `connector`
> Loaded automatically when working in `services/whatsapp-connector/`. Keep it short and true. Run `/sync-knowledge whatsapp-connector` if it drifts from the code.

## What it does

The only service that talks to Meta. It receives Meta's webhooks, turns them into our events, sends messages and templates out, and keeps templates in sync. Keep it thin: it translates between Meta and Hatch and holds no business logic about flows or chats.

## What it owns

- The `connector` database and its Postgres user. No other service's user can connect to it.
- `whatsapp_accounts` (built): WABA ID, phone number ID (unique across workspaces), display number, verified name, and the encrypted access token
- `templates` (built, 007, `V7`): synced copies of the workspace's Meta templates, workspace-scoped: `waba_id`, Meta's ID (`UNIQUE (workspace_id, meta_template_id)`), name, language, category, status, `rejected_reason`, Meta's `components` as JSONB (mapped as a `String`), `synced_at`, and `status_changed_at` from the status webhook
- `processed_messages` (built): IDs (`wamid`) of incoming messages already published, for dedupe. Not workspace-scoped. Statuses don't use it: they need no dedupe, because consumers only move a status forward.
- `sent_messages` (built, 005): one row per message Meta accepted, `message_id` → `wamid`, workspace-scoped. It's the send dedupe and the map statuses use to find our message.
- `reply_windows` (built, 005; `customer_windows` until V5 and V6 renamed it and its constraints): when each customer last wrote to each number (`phone_number_id`, `wa_id`, `last_incoming_at`), workspace-scoped, moved forward by every incoming message. The 24-hour reply window, the same name the inbox and the UI use.

## Talks to

**Listens to:** `message.send` (`whatsapp-connector.message.send`, with a `.dlq`).

**Publishes:** `message.received`, `account.connected` (004); `message.sent` (Meta accepted it, with the `wamid`) and `message.status` (sent, delivered, read, or failed with a reason) (005).

**REST endpoints:**

- `/webhooks/meta` (built in 004): `GET` answers Meta's verification. `POST` checks the signature, then publishes each incoming message as `message.received` and each status as `message.status`, for the workspace that owns the number. A `message_template_status_update` change sets the template's status in every workspace with a number from that business account (007). Open in security config; the signature is the check.
- `/api/whatsapp/accounts` (built in 004): `GET` lists the workspace's numbers, `POST` connects one (checked with Meta, WABA subscribed, token encrypted). Disconnecting is planned.
- `GET /api/templates` (007): the workspace's templates by name then language, flattened from Meta's components into `header` (format, text, example), `body`, `bodyExamples`, `footer` and `buttons` (type, text, url, phoneNumber). `POST /api/templates/sync`: sync now, answering the counts (`added`, `updated`, `removed`) and `refused`, the business accounts Meta wouldn't share, each with Meta's reason (007, Bugs fixed).

**Calls out to:** Meta Graph API. Built: `GET /{waba-id}/phone_numbers` (finds the number and proves token, WABA and number belong together), `POST /{waba-id}/subscribed_apps`, and `POST /{phone-number-id}/messages` for text (005) `template` messages (008, `MetaTemplateMessage`), and `interactive` buttons or lists (011, `MetaInteractiveMessage`). `GET /{waba-id}/message_templates` (007), every page, following `paging.next`. Timeouts: 5 s to connect, 10 s to answer.

## Key rules

- **Verify every webhook.** Check `X-Hub-Signature-256` (HMAC-SHA256 of the raw body with the app secret) before anything else. Use the raw bytes, not re-serialised JSON.
- **Webhook verification (`GET`):** return `hub.challenge` when `hub.verify_token` matches ours.
- **Answer fast.** Meta retries when we're slow or fail. The webhook's work is a lookup, an insert and a publish per message, done before answering, which takes milliseconds. Anything slower goes after the answer.
- **Dedupe** by `wamid`, insert-first (`ON CONFLICT DO NOTHING`), in one transaction with the publish. If publishing fails, the mark rolls back and Meta's retry gets through.
- **Whose message is it:** webhooks have no workspace, so `NumberOwners` finds it from `phone_number_id` with the repository's `findWorkspaceIdAcrossWorkspaces`. It's native SQL because Hibernate's `@TenantId` filter skips native queries, and it's the only read that crosses workspaces. A number no workspace connected is logged and dropped.
- **Workspace for listeners:** `message.send` runs inside `WorkspaceScope.run(event.workspaceId(), …)` (as in inbox-service), checked first by `WorkspaceTenantResolver`. Webhook work also opens `WorkspaceScope` once the owner is known, then the transaction inside it.
- **Sending (`OutgoingMessageService`):** skip a message ID already in `sent_messages`; look up the number's token through `@TenantId` (`AccessTokens`), so another workspace's number is "not connected"; refuse a closed window; send; store `sent_messages`; publish `message.sent`.
- **Meta's answers:** a 4xx (`MetaRejectedException`) publishes `message.status` FAILED with Meta's message, straight away. No answer or a 5xx is retried in code (Spring's `RetryTemplate`, 3 tries, 1 s then 2 s), then FAILED with "WhatsApp couldn't be reached…". Listener retry and the dead-letter queue are only for our own failures: database, RabbitMQ, a number not connected in the workspace (decisions.md, 2026-12-06).
- **Statuses (`StatusUpdateService`):** owner by `NumberOwners`, then message ID by `wamid` through `SentMessages`. A `wamid` we didn't send is logged and dropped with a 200 (decisions.md, 2026-12-06). `deleted` and `warning` are skipped. A failure's reason is Meta's `error_data.details`, else the error title.
- **Template sync (007, `TemplateSync`; `TemplateService` only lists):** one token per business account (`AccessTokens.byBusinessAccount`, the newest number's). Each account is read from Meta outside any transaction, then stored in one; templates match by Meta's ID, so new ones are added, changed ones updated (components compared as JSON trees) and missing ones deleted. A refused account is reported in `refused` and the others still sync. Connecting a number syncs its account in the same request (`NumberConnected`, a Spring event), and a refusal there only logs. Templates change only through the sync and the status webhook, never on a schedule (decisions.md, 2026-12-09).
- **Status webhooks (007, `TemplateStatuses`):** the workspaces come from `NumberOwners.workspacesOfBusinessAccount` (native, `...AcrossWorkspaces`). `REINSTATED` is `APPROVED`, `FLAGGED` is skipped, a change older than `status_changed_at` is ignored (a sync that changes the status sets that time too: 007, Bugs fixed), and a template not synced yet is left to the next sync.
- **Sending a template (008):** `message.send` with `template` skips the window check: that's what templates are for. `SendableTemplates.check` first finds the template by the number's business account, name and language, then refuses one that isn't APPROVED, has a media header, or gets the wrong number of values for its header and body; each refusal is `message.status` FAILED with a reason the agent can act on, and Meta is never called. Meta's request is built from the stored template and the values, never from the inbox's text (decisions.md, 2026-12-10).
- **Interactive messages (011):** `message.send` with `interactive` goes out as Meta's `button` (reply buttons, each `id` and `title`) or `list` (one section of rows, an empty description left out). They're free-form, so the window check applies as for text.
- **Taps coming in (011):** `interactive.button_reply` / `list_reply` become `message.received` type `interactive`, with the title as `text` and the ID as `choiceId`. A template quick reply (type `button`) carries its `payload` as `choiceId`. The engine decides what a tap means; the connector only passes it on.
- **24-hour window:** this is the last line of defence. `ReplyWindows.isOpen` is checked before every free-form send (text and interactive; templates skip it); outside the window, publish `message.status` FAILED, worded like the inbox's 409, and never call Meta (decisions.md, 2026-12-07).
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
- A workspace can have numbers from several business accounts, each with its own token. Anything that loops over them (the template sync) must let one account fail without dropping the others, and say which one failed (007, Bugs fixed).
- Temporary access tokens from the Meta developer dashboard expire after about 24 hours. Use a System User token for anything that should keep working.
- Meta labels some errors, a refused or expired token among them, `Content-Type: text/javascript`, though the body is JSON. `MetaGraphClient` reads that type as JSON; a client that doesn't turns Meta's refusal into "couldn't reach Meta" (004, Bugs fixed). `FakeMeta` answers token errors the same way.
- Meta's test phone number can only message a few recipient numbers you've verified in the dashboard.
- Meta can accept a send (wamid returned) and then fail it in the status webhook with "Business account has been locked": the account is restricted in WhatsApp Manager. Since 2026-12-10 our test account needs business verification before it can message, though incoming messages still arrive (009, Problems faced).
- Local development needs a public HTTPS URL for the webhook. Use ngrok or cloudflared.
- Real webhooks need three things in Meta, and each one fails silently: the app is **published** (unpublished apps only get the dashboard's test webhooks), `messages` is ticked in the app's webhook fields, and the app is **subscribed to the WABA** (`POST /{WABA_ID}/subscribed_apps`). Meta's Step 1 "Check test webhooks" panel shows events Meta created even when it never sent them.
- A Meta "test app" (a copy of the main app) has its own app secret and can't be published. Use the main app.
- Templates have a category (marketing, utility, authentication) and a status (`APPROVED`, `PENDING`, `REJECTED`, `PAUSED`, `DISABLED`). Only `APPROVED` ones can be sent.
- Interactive messages allow at most 3 reply buttons (titles up to 20). List messages allow up to 10 rows (titles up to 24, descriptions up to 72, button label up to 20). platform-service's checker enforces the same limits at publish, so a bot can't reach Meta with more.
- A template quick reply's tap comes back as type `button` with no ID of ours: its `payload` is the button's text unless the business set one. It's a customer message: it opens the reply window (008).
- `message_template_status_update` only reaches us when it's ticked in the Meta app's webhook fields, and nothing says so when it isn't. Its `message_template_id` is a number, while the Graph API's template ID is a string (007).
- Meta's template list carries `example` only for templates created with examples. Without one, a variable shows as `{{1}}` in the preview (007).
- Postgres hands JSONB back normalised (keys reordered, spaces dropped), so compare stored components as JSON trees, never as text (007).
- Incoming media arrives as a media ID. You download it with the access token, and the download URL expires.
- Two first messages from the same customer at the same instant: the second fails `reply_windows`' unique key. The insert is flushed before the publish, so that webhook answers 500 and Meta's retry finds the row.
- Customers who wrote before `reply_windows` existed (or before a number was connected) have no window, so replies to them are refused until they write again.
- Disconnecting a number (not built yet) must delete its `reply_windows` rows, or the next workspace to connect it collides with rows it can't see.
- WhatsApp's API has no idempotency key. If our commit fails after Meta accepted a message, the retry sends it again. Rare, accepted.

## Open questions

- Onboarding: start with manually pasting a token and IDs. Meta's Embedded Signup is a nice-to-have later, since it needs app review.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `connector` database, RabbitMQ and health. No tables yet.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): resource server: every request needs a valid Keycloak token (health stays public).
- [004-connect-and-receive](../features/004-connect-and-receive/technical.md): the webhook (slice 1), connecting a number with its token encrypted (slice 2), `message.received` with dedupe and the owner lookup (slice 3).
- [006-meta-simulator](../features/006-meta-simulator/technical.md): the Graph API's address comes from `META_GRAPH_URL`.
- [005-live-chat-and-replies](../features/005-live-chat-and-replies/technical.md): sending with `sent_messages` and `message.sent` (slice 1), statuses and Meta's refusals as `message.status` (slice 2), `reply_windows` (slice 3).
- [007-template-sync](../features/007-template-sync/technical.md): `templates` and `GET`/`POST /api/templates` (slice 1), the status webhook and the sync on connect (slice 2), examples and button targets for the preview (slice 3), each refused account reported (Bugs fixed).
- [008-send-a-template](../features/008-send-a-template/technical.md): `SendableTemplates`, `MetaTemplateMessage` and the template branch of `OutgoingMessageService` (slice 1), a quick-reply tap passed on as `button` (slice 3).
- [011-send-template-and-choices](../features/011-send-template-and-choices/technical.md): `MetaInteractiveMessage` and `MetaGraphClient.sendInteractive`, and reading `button_reply`, `list_reply` and a quick reply's payload as `choiceId` (slice 2); the list's tests (slice 3).

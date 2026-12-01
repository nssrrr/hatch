# whatsapp-connector

> **Status:** running with its database and RabbitMQ, no features yet · **Base package:** `com.hatch.connector` · **Port:** 8082 · **Database:** `connector`
> Loaded automatically when working in `services/whatsapp-connector/`. Keep it short and true. Run `/sync-knowledge whatsapp-connector` if it drifts from the code.

## What it does

The only service that talks to Meta. It receives Meta's webhooks, turns them into our events, sends messages and templates out, and keeps templates in sync. Keep it thin: it translates between Meta and Hatch and holds no business logic about flows or chats.

## What it owns

- The `connector` database and its Postgres user. No other service's user can connect to it.
- `whatsapp_accounts`: WABA ID, phone number ID, display number, and the encrypted access token
- `templates`: synced copies of the customer's Meta templates, with their approval status
- `processed_webhooks`: message IDs (`wamid`) we've already handled, for dedupe
- The time of each contact's last incoming message, for the 24-hour window

## Talks to

**Listens to:** `message.send`.

**Publishes:** `message.received`, `message.sent` (Meta accepted it, includes the `wamid`), `message.status` (delivered, read, failed with reason), `account.connected`.

**REST endpoints (planned):**

- `/webhooks/meta`: `GET` for Meta's verification, `POST` for events
- `/api/whatsapp/accounts`: connect, list and disconnect numbers
- `/api/templates`: list templates, sync now

**Calls out to:** Meta Graph API. Sending is `POST /{phone-number-id}/messages`. Templates come from `GET /{waba-id}/message_templates`.

## Key rules

- **Verify every webhook.** Check `X-Hub-Signature-256` (HMAC-SHA256 of the raw body with the app secret) before anything else. Use the raw bytes, not re-serialised JSON.
- **Webhook verification (`GET`):** return `hub.challenge` when `hub.verify_token` matches ours.
- **Answer fast.** Return 200 right away and do the work async. Meta retries when we're slow or fail.
- **Dedupe** by `wamid`.
- **24-hour window:** this is the last line of defence. Refuse free-form sends outside the window and publish `message.status` failed with a clear reason.
- Keep the Graph API version in one config property.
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
- Templates have a category (marketing, utility, authentication) and a status (`APPROVED`, `PENDING`, `REJECTED`, `PAUSED`, `DISABLED`). Only `APPROVED` ones can be sent.
- Interactive messages allow at most 3 reply buttons. List messages allow up to 10 rows.
- Incoming media arrives as a media ID. You download it with the access token, and the download URL expires.

## Open questions

- Onboarding: start with manually pasting a token and IDs. Meta's Embedded Signup is a nice-to-have later, since it needs app review.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `connector` database, RabbitMQ and health. No tables yet.

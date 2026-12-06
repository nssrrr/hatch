# inbox-service

> **Status:** on staging: stores incoming messages from `message.received` and serves the inbox list and chat history (004) · **Base package:** `com.hatch.inbox` · **Port:** 8084 · **Database:** `inbox`
> Loaded automatically when working in `services/inbox-service/`. Keep it short and true. Run `/sync-knowledge inbox-service` if it drifts from the code.

## What it does

The live chat. It stores every contact, conversation and message from both directions (customer, bot, agent). It pushes updates to the browser in real time and lets a person reply or take over from the bot. It should feel like a messaging app, not a ticketing system.

## What it owns

- The `inbox` database and its Postgres user. No other service's user can connect to it.
All workspace-scoped with `@TenantId`, in `com.hatch.inbox.conversation`:

- `contacts`: WhatsApp ID (`wa_id`, unique per workspace) and the newest profile name. The same person messaging two workspaces is two contacts.
- `conversations`: one per contact per WhatsApp number (`phone_number_id`), with `last_message_at` and `last_incoming_at` (for the 24-hour window). Planned: state (bot, human, closed).
- `messages`: `wamid` (unique, the dedupe key), direction, type, text, `sent_at` (Meta's time) and `stored_at` (ours, the tiebreaker). Planned: sender (bot or agent) and status, with 005.

## Talks to

**Listens to:** `message.received` (built: queue `inbox-service.message.received`, dead letters in `inbox-service.message.received.dlq`). Planned: `message.sent`, `message.status`, `conversation.handover.requested`.

**Publishes:** `message.send` (agent replies), `conversation.takeover`, `conversation.released`.

**REST endpoints:**

- `GET /api/inbox/conversations` (built): every conversation, newest first, with contact and last message. Planned: filters, unread counts, paging.
- `GET /api/inbox/conversations/{id}/messages` (built): the history, oldest first; 404 for another workspace's conversation. Planned: `POST` to send a reply (005), paging.
- Planned: `/api/inbox/conversations/{id}/takeover` and `/release`
- Planned: `/api/inbox/contacts`

**WebSocket:** `/ws/inbox` (STOMP), one topic per workspace for new messages and status updates.

**Calls out to:** nothing external.

## Key rules

- **Workspace:** web requests get it from `X-Workspace-Id`; event listeners from the event, through `WorkspaceScope.run(workspaceId, work)`, which `WorkspaceTenantResolver` checks first. Open the transaction inside the scope (the listener isn't `@Transactional`, the service it calls is), because Hibernate asks for the workspace when the session opens.
- **Idempotent by `wamid`:** storing a message that's already there is a no-op.
- **Failing events:** tried 3 times, 1 second apart, then dead-lettered (`application.yml`, `MessagingConfig`). Never requeued forever.
- Order messages by Meta's timestamp (`sent_at`), then `stored_at`: Meta's timestamps are whole seconds, so two quick messages tie (decisions.md, 2026-12-06). A conversation's times only move forward, because messages can arrive out of order.
- Bot messages show up in the inbox too, via `message.sent`.
- Outside the 24-hour window an agent can't send free text. The UI offers a template instead.
- Taking over pauses the bot for that conversation until the agent releases it.
- Show an agent's message straight away as "sending", then update it with the status ticks.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

- Entities get their ID in the constructor, so Spring Data's `save` merges a new one (a `SELECT`, then the `INSERT` at flush). Set every `NOT NULL` field before `save`, and use the instance `save` returns.

## Open questions

- Contacts live here (decisions.md, 2026-12-05). If flows need to save custom fields on a contact, the engine publishes `contact.updated`. Decide when we build the Set variable node.
- Meta's newer `user_id` (business-scoped user ID, for WhatsApp usernames) next to `wa_id`: contacts are keyed by `wa_id` for now. Revisit when Meta sends messages without one.
- Should a takeover be released automatically after some time with no activity?

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `inbox` database, RabbitMQ and health. No tables yet.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): resource server: every request needs a valid Keycloak token (health stays public).
- [004-connect-and-receive](../features/004-connect-and-receive/technical.md): its first tables, `WorkspaceScope`, and the `message.received` listener (slice 3); `stored_at`, the conversation list and history endpoints, and its exception handler (slice 4).

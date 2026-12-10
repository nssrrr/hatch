# inbox-service

> **Status:** on staging: stores incoming messages (004), agents' replies with their ticks, the 24-hour window, and live updates over a WebSocket (005), the bot's messages (009) · **Base package:** `com.hatch.inbox` · **Port:** 8084 · **Database:** `inbox`
> Loaded automatically when working in `services/inbox-service/`. Keep it short and true. Run `/sync-knowledge inbox-service` if it drifts from the code.

## What it does

The live chat. It stores every contact, conversation and message from both directions (customer, bot, agent). It pushes updates to the browser in real time and lets a person reply or take over from the bot. It should feel like a messaging app, not a ticketing system.

## What it owns

- The `inbox` database and its Postgres user. No other service's user can connect to it.
All workspace-scoped with `@TenantId`, in `com.hatch.inbox.conversation`:

- `contacts`: WhatsApp ID (`wa_id`, unique per workspace) and the newest profile name. The same person messaging two workspaces is two contacts.
- `conversations`: one per contact per WhatsApp number (`phone_number_id`), with `last_message_at` and `last_incoming_at` (for the 24-hour window). Planned: state (bot, human, closed).
- `messages`: `wamid` (unique; null for a reply until Meta accepts it), direction, type, text, `sent_at` (Meta's time) and `stored_at` (ours, the tiebreaker). Our side's messages (replies and the bot's) also have `sender` (`AGENT` or `BOT`, null for incoming; 009), `status` (`SENDING`, `SENT`, `DELIVERED`, `READ`, `FAILED`), `failure_reason`, `sent_by` (Keycloak subject) and `sent_by_name` (copied from the token, since users live in Keycloak). The ID of a reply comes from the browser.

In memory, in `com.hatch.inbox.live`: the open WebSockets, per workspace.

## Talks to

**Listens to** (each with its own queue and `.dlq`):

- `message.received` (`inbox-service.message.received`): stores the message, contact and conversation.
- `message.sent` (`inbox-service.message.sent`): sets the reply's `wamid` and SENT.
- `message.status` (`inbox-service.message.status`): moves the reply's status forward, with the reason when it failed.
- `message.send` (`inbox-service.message.send`): stores the bot's messages (`sender: BOT`) as outgoing, `SENDING`, in the customer's conversation (`BotMessages`), so `message.sent` and `message.status` move their ticks like a reply's. Agents' `message.send` is left alone: `ReplyService` stored it already. Idempotent by message ID.
- Planned: `conversation.handover.requested`.

**Publishes:** `message.send` (an agent's reply, `sender: AGENT`), inside the request's transaction. Planned: `conversation.takeover`, `conversation.released`.

**REST endpoints:**

- `GET /api/inbox/conversations`: every conversation, newest first, with contact, last message and `replyWindowClosesAt`. Planned: filters, unread counts, paging.
- `GET /api/inbox/conversations/{id}/messages`: the history, oldest first, with status, failure reason and sender's name; 404 for another workspace's conversation. Planned: paging.
- `POST /api/inbox/conversations/{id}/messages` with `{ "id": "<uuid>", "text": "…" }`: 201 with the reply (also for a retry with the same ID); 400 for blank text or more than 4096 characters; 404 for another workspace's conversation; 409 when the 24-hour window is closed.
- Planned: `/api/inbox/conversations/{id}/takeover` and `/release`, `/api/inbox/contacts`.

**WebSocket:** `/ws/inbox` (`InboxSockets`, a plain `TextWebSocketHandler`, no STOMP). The workspace comes from `X-Workspace-Id`, which the gateway sets from `?workspace=` after checking it. Server to browser only: `{"conversationId": "…"}` after a change to that conversation commits. The browser reloads over REST.

**Calls out to:** nothing external.

## Key rules

- **Workspace:** web requests get it from `X-Workspace-Id`; event listeners from the event, through `WorkspaceScope.run(workspaceId, work)`, which `WorkspaceTenantResolver` checks first. Open the transaction inside the scope (the listener isn't `@Transactional`, the service it calls is), because Hibernate asks for the workspace when the session opens.
- **Idempotent:** an incoming message by `wamid`; a reply by its ID (a second POST returns the stored reply and sends nothing).
- **A reply is one transaction:** check the text, refuse a closed window, store it as SENDING, move `last_message_at`, publish `message.send`. If publishing fails, nothing is stored.
- **24-hour window:** `Conversation.replyWindowClosesAt` (24 hours after `last_incoming_at`) is the only place the rule lives. The API gives the browser that time, not the rule.
- **Statuses only move forward** (enum order). FAILED is final, and ignored once the reply was delivered or read. Duplicates and out-of-order statuses are harmless, so there's no dedupe table.
- **Live pushes go after commit:** services publish `ConversationChanged` (a Spring application event) inside their transaction; `InboxSockets.push` is a `@TransactionalEventListener`. A failed push is logged, never thrown: an exception after commit would make the RabbitMQ listener redo finished work.
- **The socket carries IDs only, never content,** so a socket that outlives its user's access leaks nothing. Any origin is accepted (the gateway rewrites `Host`); the gateway's `SameSite=Lax` cookie stops cross-site sockets (decisions.md, 2026-12-07).
- **Failing events:** tried 3 times, 1 second apart, then dead-lettered (`application.yml`, `MessagingConfig`). Never requeued forever.
- Order messages by Meta's timestamp (`sent_at`), then `stored_at`: Meta's timestamps are whole seconds, so two quick messages tie (decisions.md, 2026-12-06). A conversation's times only move forward, because messages can arrive out of order.
- **Bot messages come from `message.send`,** not `message.sent`: a message refused before Meta never gets `message.sent`, and would be invisible. The bot's answer races the customer's message (separate queues); when it arrives first, it throws for want of a conversation and the retry stores it a second later (009).
- **`sender` is on the event** because an agent's reply is published before its commit, so the `message.send` listener could see it before it's stored and take it for the bot's (decisions.md, 2026-12-10).
- Taking over pauses the bot for that conversation until the agent releases it (planned, 011). Until then the bot answers whatever a person is doing in the same chat.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

- Entities get their ID in the constructor, so Spring Data's `save` merges a new one (a `SELECT`, then the `INSERT` at flush). Set every `NOT NULL` field before `save`, and use the instance `save` returns.
- `@TenantId` is filled in at flush, so a new entity's `workspaceId` is null until then. Take the workspace from the event or a loaded entity (005, Problems faced).
- The sockets live in this instance's memory. A second instance would need a RabbitMQ fanout so each one pushes to its own sockets.
- Each socket is wrapped in `ConcurrentWebSocketSessionDecorator` (5 s, 64 KB), so one slow browser is dropped instead of holding up the rest.

## Open questions

- Contacts live here (decisions.md, 2026-12-05). If flows need to save custom fields on a contact, the engine publishes `contact.updated`. Decide when we build the Set variable node.
- Meta's newer `user_id` (business-scoped user ID, for WhatsApp usernames) next to `wa_id`: contacts are keyed by `wa_id` for now. Revisit when Meta sends messages without one.
- Should a takeover be released automatically after some time with no activity?

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `inbox` database, RabbitMQ and health. No tables yet.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): resource server: every request needs a valid Keycloak token (health stays public).
- [004-connect-and-receive](../features/004-connect-and-receive/technical.md): its first tables, `WorkspaceScope`, and the `message.received` listener (slice 3); `stored_at`, the conversation list and history endpoints, and its exception handler (slice 4).
- [005-live-chat-and-replies](../features/005-live-chat-and-replies/technical.md): replies and `message.send` (slice 1), `message.sent` and `message.status` (slices 1 and 2), `replyWindowClosesAt` (slice 3), `/ws/inbox` (slice 4).
- [009-first-bot](../features/009-first-bot/technical.md): the `message.send` listener, `BotMessages` and `messages.sender` (slice 4).

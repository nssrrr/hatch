# inbox-service

> **Status:** on staging: stores incoming messages (004), agents' replies with their ticks, the 24-hour window, and live updates over a WebSocket (005), templates an agent sends (008), the bot's messages (009), with a bot's templates in full and the choices of its buttons and lists (011), and who has each chat: a bot's hand over, an agent's take over and hand back (012) · **Base package:** `com.hatch.inbox` · **Port:** 8084 · **Database:** `inbox`
> Loaded automatically when working in `services/inbox-service/`. Keep it short and true. Run `/sync-knowledge inbox-service` if it drifts from the code.

## What it does

The live chat. It stores every contact, conversation and message from both directions (customer, bot, agent). It pushes updates to the browser in real time and lets a person reply or take over from the bot. It should feel like a messaging app, not a ticketing system.

## What it owns

- The `inbox` database and its Postgres user. No other service's user can connect to it.
All workspace-scoped with `@TenantId`, in `com.hatch.inbox.conversation`:

- `contacts`: WhatsApp ID (`wa_id`, unique per workspace) and the newest profile name. The same person messaging two workspaces is two contacts.
- `conversations`: one per contact per WhatsApp number (`phone_number_id`), with `last_message_at` and `last_incoming_at` (for the 24-hour window), and `handled_by` (`BOT` or `TEAM`, `V8`; 012) with `handled_by_changed_at` and the last handover's `handed_over_by_flow`, `handover_note` and `handed_over_at`, and the agent who took it over, `taken_over_by` (`V9`).
- `messages`: `wamid` (unique; null for a reply until Meta accepts it), direction, type, text, `sent_at` (Meta's time) and `stored_at` (ours, the tiebreaker). Our side's messages (replies and the bot's) also have `sender` (`AGENT` or `BOT`, null for incoming; 009), `status` (`SENDING`, `SENT`, `DELIVERED`, `READ`, `FAILED`), `failure_reason`, `sent_by` (Keycloak subject) and `sent_by_name` (copied from the token, since users live in Keycloak). The ID of a reply comes from the browser. A template keeps `template_name` and `template_language` (`V6`, 008), whether an agent or a bot sent it (011 slice 1), and a bot's interactive message keeps `choices` (JSONB, the titles in order, `V7`; 011 slice 2), for the bubble.

In memory, in `com.hatch.inbox.live`: the open WebSockets, per workspace.

## Talks to

**Listens to** (each with its own queue and `.dlq`):

- `message.received` (`inbox-service.message.received`): stores the message, contact and conversation.
- `message.sent` (`inbox-service.message.sent`): sets the reply's `wamid` and SENT.
- `message.status` (`inbox-service.message.status`): moves the reply's status forward, with the reason when it failed.
- `message.send` (`inbox-service.message.send`): stores the bot's messages (`sender: BOT`) as outgoing, `SENDING`, in the customer's conversation (`BotMessages`), so `message.sent` and `message.status` move their ticks like a reply's. Agents' `message.send` is left alone: `ReplyService` stored it already. Idempotent by message ID.
- `conversation.handed_over` (`inbox-service.conversation.handed_over`): marks the conversation `TEAM`, with the bot's name and note (`TeamChats`; 012 slice 1). Only a newer change counts. When it overtakes the customer's message, it throws and the retry finds the conversation.

**Publishes:** `message.send` (an agent's reply or template, `sender: AGENT`; a template with its `template` field, 008), inside the request's transaction. `conversation.taken_over` (an agent took the chat, by the button or by replying) and `conversation.handed_back`, also inside the request's transaction (`TeamChats`, 012).

**REST endpoints:**

- `GET /api/inbox/conversations`: every conversation, newest first, with contact, last message, `replyWindowClosesAt`, and `handledBy`, `handedOverBy`, `handoverNote`, `handedOverAt`, `takenOverBy`, `takenOverAt`. Planned: filters, unread counts, paging.
- `GET /api/inbox/conversations/{id}/messages?before=<messageId>&limit=<n>`: a page of the history, oldest first, with status, failure reason and sender's name. Without `before`, the newest page; with it, the page just before that message. `limit` is 1 to 100, 50 by default; a shorter page means the chat's start. Keyset on `(sent_at, stored_at, id)` (016). 400 for a limit out of range; 404 for another workspace's conversation, or a `before` that isn't in this chat.
- `POST /api/inbox/conversations/{id}/messages` with `{ "id": "<uuid>", "text": "…" }`: 201 with the reply (also for a retry with the same ID); 400 for blank text or more than 4096 characters; 404 for another workspace's conversation; 409 when the 24-hour window is closed.
- `POST /api/inbox/conversations/{id}/templates` with `{ id, name, language, headerValues, bodyValues, text }` (008, `TemplateSendService`): 201 with the message (also for a retry with the same ID); 400 for a blank value or a missing name; 404 for another workspace's conversation. No window check: a template is how a closed chat is reopened. `text` is the filled-in body the browser previewed, for the chat to show; the connector builds what WhatsApp gets (decisions.md, 2026-12-10). Sending one takes the chat over, like a reply.
- `POST /api/inbox/conversations/{id}/take-over` and `/hand-back`: 204, also when nothing changes (and then nothing is published); 404 for another workspace's conversation (012).
- Planned: `/api/inbox/contacts`.

**WebSocket:** `/ws/inbox` (`InboxSockets`, a plain `TextWebSocketHandler`, no STOMP). The workspace comes from `X-Workspace-Id`, which the gateway sets from `?workspace=` after checking it. Server to browser only: `{"conversationId": "…"}` after a change to that conversation commits. The browser reloads over REST.

**Calls out to:** nothing external.

## Key rules

- **Workspace:** web requests get it from `X-Workspace-Id`; event listeners from the event, through `WorkspaceScope.run(workspaceId, work)`, which `WorkspaceTenantResolver` checks first. Open the transaction inside the scope (the listener isn't `@Transactional`, the service it calls is), because Hibernate asks for the workspace when the session opens.
- **Idempotent:** an incoming message by `wamid`; a reply by its ID (a second POST returns the stored reply and sends nothing).
- **A template is stored and published like a reply,** as `type: template` with its name and language, then moved by `message.sent` and `message.status` through the same code. The inbox has no templates of its own: the connector owns them and refuses a template that can't be sent.
- **A reply is one transaction:** check the text, refuse a closed window, store it as SENDING, move `last_message_at`, publish `message.send`. If publishing fails, nothing is stored.
- **24-hour window:** `Conversation.replyWindowClosesAt` (24 hours after `last_incoming_at`) is the only place the rule lives. The API gives the browser that time, not the rule.
- **Statuses only move forward** (enum order). FAILED is final, and ignored once the reply was delivered or read. Duplicates and out-of-order statuses are harmless, so there's no dedupe table.
- **Live pushes go after commit:** services publish `ConversationChanged` (a Spring application event) inside their transaction; `InboxSockets.push` is a `@TransactionalEventListener`. A failed push is logged, never thrown: an exception after commit would make the RabbitMQ listener redo finished work.
- **The socket carries IDs only, never content,** so a socket that outlives its user's access leaks nothing. Any origin is accepted (the gateway rewrites `Host`); the gateway's `SameSite=Lax` cookie stops cross-site sockets (decisions.md, 2026-12-07).
- **Failing events:** tried 3 times, 1 second apart, then dead-lettered (`application.yml`, `MessagingConfig`). Never requeued forever.
- Order messages by Meta's timestamp (`sent_at`), then `stored_at`: Meta's timestamps are whole seconds, so two quick messages tie (decisions.md, 2026-12-06). A conversation's times only move forward, because messages can arrive out of order.
- **Bot messages come from `message.send`,** not `message.sent`: a message refused before Meta never gets `message.sent`, and would be invisible. The bot's answer races the customer's message (separate queues); when it arrives first, it throws for want of a conversation and the retry stores it a second later (009).
- **`sender` is on the event** because an agent's reply is published before its commit, so the `message.send` listener could see it before it's stored and take it for the bot's (decisions.md, 2026-12-10).
- **A tap is just an incoming message:** a tapped button or list choice is stored as type `interactive`, a template's quick reply as `button`, with the title as text. The bubble marks them; what the tap means is the engine's business (011).
- **Who has the chat** (012): a bot's Hand over makes it the team's (the engine keeps its own pause and goes quiet). An agent can take any chat the bots have, and replying or sending a template takes it too, so a bot never talks over a person (decisions.md, 2026-12-12). Hand back is manual. Only a newer bot handover counts; an agent's change happens now, so it needs no comparison.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

- Entities get their ID in the constructor, so Spring Data's `save` merges a new one (a `SELECT`, then the `INSERT` at flush). Set every `NOT NULL` field before `save`, and use the instance `save` returns.
- `@TenantId` is filled in at flush, so a new entity's `workspaceId` is null until then. Take the workspace from the event or a loaded entity (005, Problems faced).
- `Conversation` is `@DynamicUpdate`. A customer's message, the bot's answer and a handover arrive on separate queues and change the same row within milliseconds. With full-row updates, the later commits wrote back an old `handled_by` (012, Bugs fixed). Keep it, and keep each change to its own columns.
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
- [008-send-a-template](../features/008-send-a-template/technical.md): `POST …/templates`, `TemplateSendService` and `V6__message_template.sql` (slice 1). A tapped quick reply needed no change: it's stored as any incoming `button` message (slice 3).
- [009-first-bot](../features/009-first-bot/technical.md): the `message.send` listener, `BotMessages` and `messages.sender` (slice 4).
- [011-send-template-and-choices](../features/011-send-template-and-choices/technical.md): a bot's template keeps its name and language (slice 1); `V7__message_choices.sql` and `choices` on `MessageDto` (slice 2).
- [012-hand-over-and-delay](../features/012-hand-over-and-delay/technical.md): `V8__conversation_handled_by.sql`, `TeamChats` and the `conversation.handed_over` listener, `@DynamicUpdate` on `Conversation` (slice 1); `V9`, take over and hand back, a reply taking over, and the two events (slice 2).

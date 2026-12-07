# 005 Live chat and replies: technical

> **Status:** done · **Services:** inbox-service, whatsapp-connector, gateway, shared-events, frontend, meta-simulator · **Started:** 2026-12-06 · **Done:** 2026-12-07
> Business side: [product.md](product.md)

## Summary

Agents reply from the inbox. inbox-service stores the reply as an outgoing message ("sending"), refuses it outside the 24-hour window, and publishes `message.send`. whatsapp-connector sends it through the Graph API and publishes `message.sent` with Meta's `wamid`. Meta's status webhooks become `message.status`, which move the reply's ticks forward (delivered, read, failed with a reason). The connector also keeps its own record of each customer's window as the last line of defence. Last, a WebSocket from inbox-service, through the gateway, tells the browser which conversation changed, so the inbox stops polling. The Meta simulator learns to receive messages and send status webhooks, so all of it can be checked on staging without a real phone.

## Plan

### Approach

**Sending.** The browser picks the message ID (`crypto.randomUUID()`) and posts the reply with it, so a double-click or a retried request is the same message. The inbox stores the message and the conversation's new `last_message_at`, and publishes `message.send`, in one transaction: if publishing fails, the request fails and nothing is stored. The connector dedupes on that message ID (`sent_messages`, insert first), sends, and publishes `message.sent`. If Meta refuses the message, or doesn't answer after a few retries with backoff, the connector publishes `message.status` failed with the reason. Only our own infrastructure failing (database, RabbitMQ) goes to listener retry and the dead-letter queue. A failed reply stays failed; the agent sends it again as a new message.

**Statuses.** The webhook already receives `statuses[]` and ignores them. It now finds the workspace through `NumberOwners`, as for messages, maps the `wamid` back to our message ID through `sent_messages`, and publishes `message.status`. The inbox only ever moves a status forward (SENDING → SENT → DELIVERED → READ), and FAILED applies unless the message was already delivered or read. Duplicates and out-of-order statuses are harmless, so they need no dedupe table.

**24-hour window.** The inbox checks `conversations.last_incoming_at` before storing a reply (409 when the window is closed) and gives the frontend that time, so the composer can show how long is left. The connector keeps `customer_windows` from incoming webhooks and refuses a free-form send outside the window with `message.status` failed. Meta enforces the window too, so the connector's check only matters if the inbox's is ever skipped or the two disagree.

**Live updates.** inbox-service serves a plain WebSocket at `/ws/inbox`. After a commit that changes a conversation (new message, reply, status), it sends `{"conversationId": "…"}` to every socket of that workspace. The browser reloads that data over REST. Browsers can't set headers on a WebSocket, so the frontend passes the workspace as `?workspace=<id>`. The gateway checks it against the user's memberships, like `X-Workspace-Id`, and forwards it as that header. The socket carries only IDs, never message content. So a socket that outlives the user's token or membership leaks nothing: every read still goes through REST with a fresh check.

Rejected:

- **STOMP over WebSocket** (what the inbox knowledge file planned): topics, acks and a frontend library for what is one kind of hint.
- **Server-sent events:** no new dependency, but the gateway route, Caddy, the dev proxy and decisions.md (the reactive gateway, chosen for WebSockets) already plan for WebSocket.
- **Pushing whole messages over the socket:** two ways to get the same data, and a stale socket could keep receiving content after the user loses access.
- **Checking the window only in the connector:** the agent would only learn about it after the fact, and the inbox already has `last_incoming_at`.
- **An outbox table for `message.send`:** more machinery than a publish inside the request's transaction warrants at this size.

### Changes per service

| Service | Change |
|---|---|
| shared-events | `MessageSend`, `MessageSent`, `MessageStatus` records. |
| inbox-service | V3 migration. `POST .../messages` with the window check, publishes `message.send`. Listens to `message.sent` and `message.status`. DTOs gain status, failure reason, who sent it, and `lastIncomingAt`. Slice 4: the WebSocket endpoint and its pushes (**new dependency: `spring-boot-starter-websocket`**). |
| whatsapp-connector | `WorkspaceScope` (as in inbox-service) for the new listener. `message.send` listener, `MetaGraphClient.sendText`, `sent_messages`. Statuses from the webhook become `message.status`. Slice 3: `customer_windows` and the refusal. |
| gateway | `WorkspaceMembershipFilter` reads `?workspace=` on `/ws/**` when there's no header (slice 4). The route already exists with `TokenRelay`. |
| frontend | Composer in the chat view, the reply shown straight away, ticks, failed replies with the reason, the sender's name, the window countdown and closed state. Slice 4: one `LiveUpdates` WebSocket for the app, with reconnect. Polling goes, and a one-minute clock keeps "5 min ago" and the countdown fresh. |
| meta-simulator | `POST /{version}/{phone-number-id}/messages`, the business's replies on the pretend phone, status webhooks (sent, delivered, read). |
| infra | Nothing expected: Caddy and the dev proxy already pass `/ws/*`. |

### Data

**inbox-service, `V3__outgoing_messages.sql`:**

- `messages.wamid` becomes nullable, because a reply has no `wamid` until Meta accepts it. It stays unique, and Postgres allows many NULLs.
- New on `messages`:
  - `status` (`SENDING`, `SENT`, `DELIVERED`, `READ`, `FAILED`; null for incoming messages);
  - `failure_reason`;
  - `sent_by` (the Keycloak subject);
  - `sent_by_name` (the token's `name`, copied, because users live in Keycloak).
- The message ID comes from the browser. A reply whose ID already exists in the workspace returns that message. An ID taken in another workspace hits the primary key and returns 409, without revealing anything.

**whatsapp-connector:**

- `V3__sent_messages.sql`: `sent_messages(message_id PK, workspace_id, wamid UNIQUE NULL, sent_at)`, workspace-scoped. It serves as the send dedupe and the `wamid` → message ID map for statuses.
- `V4__customer_windows.sql` (slice 3): `customer_windows(phone_number_id, wa_id, workspace_id, last_incoming_at)`, primary key `(phone_number_id, wa_id)`. Each incoming message upserts it forward-only, in the same transaction as its publish.

### Events and APIs

**Events** (add to `shared-events.md` as each one lands):

- `message.send`: `MessageSend(eventId, workspaceId, occurredAt, messageId, phoneNumberId, to, type, text)`. `messageId` is the dedupe key. The connector listens (`whatsapp-connector.message.send`).
- `message.sent`: `MessageSent(eventId, workspaceId, occurredAt, messageId, wamid)`. The inbox listens and sets the `wamid` and SENT. Fields for bot messages (what was sent, to whom) get added in milestone 4, when the inbox has to store messages it didn't create.
- `message.status`: `MessageStatus(eventId, workspaceId, occurredAt, messageId, wamid, status, reason, at)`. `wamid` is null when the connector refused before calling Meta. `reason` is set only for FAILED. The inbox listens.

**REST (inbox-service):**

- `POST /api/inbox/conversations/{id}/messages`, body `{ "id": "<uuid>", "text": "…" }`:
  - 201 with the message;
  - 200 when that ID was already sent;
  - 400 for blank text or more than 4096 characters (WhatsApp's limit);
  - 404 for another workspace's conversation;
  - 409 when the 24-hour window is closed.
- `MessageDto` gains `status`, `failureReason`, `sentByName`. `ConversationDto` gains `lastIncomingAt`.

**WebSocket (slice 4):** `/ws/inbox?workspace=<id>`. Server to browser only: `{"conversationId": "…"}` after any change to that conversation.

**Meta Graph API:** `POST /{version}/{phone-number-id}/messages` with `{"messaging_product": "whatsapp", "recipient_type": "individual", "to": "…", "type": "text", "text": {"body": "…"}}`. The answer is `{"messaging_product": "whatsapp", "contacts": [{"input", "wa_id"}], "messages": [{"id": "wamid…"}]}`.

### Slices

Each slice runs end to end and can be shown to someone.

1. [x] **Reply from the inbox.** **Done 2026-12-06.**
   - The composer posts the reply. The inbox stores it (sending, with who sent it), refuses it with 409 outside the window, and publishes `message.send`.
   - The connector sends it, dedupes it and publishes `message.sent`. The inbox marks it sent.
   - The simulator accepts the send and shows the reply on the pretend phone.
   - The bubble shows a clock, then one tick, plus the agent's name.
   - **Check on staging:** reply to Robin from Brave, and the reply appears on the pretend phone.
2. [x] **Ticks and failures.** **Done 2026-12-07.**
   - The simulator sends `sent` and `delivered` status webhooks, then `read` when the pretend customer opens the chat.
   - The connector turns `statuses[]` into `message.status`. The inbox moves the status forward.
   - The bubble shows two ticks, blue ticks, or red with Meta's reason.
   - **Check on staging:** delivered, then blue once the chat is opened on the pretend phone. A failed send shows its reason.
3. [x] **The 24-hour window.** **Done 2026-12-07.**
   - The composer shows "You can reply for another N hours". Once the window has passed, the composer closes and says why.
   - The connector keeps `customer_windows` and refuses free-form sends outside the window with `message.status` failed.
   - **Check on staging:** a chat whose customer hasn't written for a day (Lina's, last message 2026-12-05) is closed. Robin's is open.
4. [x] **Live updates.** **Done 2026-12-07.**
   - inbox-service serves `/ws/inbox`, and the gateway checks the workspace from `?workspace=`. Changes are pushed after commit.
   - The frontend keeps one socket, reconnects with backoff, reloads what changed, and catches up after a reconnect. Polling goes.
   - **Check on staging:** a message from the pretend phone and its ticks appear in Brave within a second, without the 5-second wait.

### Assumptions

- Text replies only. No media, templates, reactions or replying to a specific message.
- Outside the window the composer is simply closed. Sending a template to reopen a chat comes with milestone 3.
- Takeover and pausing a bot come with bots (milestone 4). Until then nothing else replies, so there's nothing to take over from.
- No unread counts, assignment or marking customers' messages as read on WhatsApp (Meta's mark-as-read call).
- One inbox-service instance, so the WebSocket sessions live in its memory. More instances would need a RabbitMQ fanout to every instance.
- The sender's name comes from the access token's `name` claim, and is copied onto the message so the history keeps it.
- ~~The simulator doesn't mimic Meta's own window error (131047) in this feature.~~ Changed in slice 2: it does, as the way to show a failed reply on staging (see Implementation notes).

### Risks

- **Double send:** if Meta accepts a reply but our call times out, we mark it failed and the agent may send it again. WhatsApp's API has no idempotency key, so this can't be closed fully. The retry-and-fail rule keeps it rare and visible.
- **A status before its send commits:** Meta can send the `sent` status very quickly. If it arrives before the connector's transaction that stored the `wamid` commits, the lookup misses. Decide in slice 2: answer 500 so Meta retries, or keep the status for a moment. Statuses for messages Hatch didn't send must not loop forever either way.
- **WebSocket through the reactive gateway:** `TokenRelay` on the handshake, the query-parameter workspace check, and Caddy on staging are untried together. Proxies may close quiet sockets, so the frontend must reconnect and catch up.
- **Schema change on `messages`:** `wamid` loses `NOT NULL`, and four columns are added. Old rows are incoming messages, which need none of them.
- **Windows the connector never saw:** customers who wrote before slice 3 have no `customer_windows` row, so the connector refuses replies to them until they write again. That only affects old test chats on staging.
- **The simulator's memory:** a restart loses the pretend phone's history and which WABAs are subscribed. Hatch's data is unaffected.

## Implementation notes

### Where it ended up differing from the plan

Each one is explained in its slice below.

- A retried reply answers 201, not 200. An ID taken in another workspace answers 500, not 409.
- `sent_messages.wamid` is `NOT NULL`, and the connector's send dedupe is check-then-insert.
- `failure_reason` arrived in its own migration (V4) in slice 2, not in V3.
- `customer_windows` has a UUID key plus a unique `(phone_number_id, wa_id)`, not a composite key, and is upserted through `@TenantId`, not `ON CONFLICT`.
- At close, the connector's `CustomerWindow` / `customer_windows` became `ReplyWindow` / `reply_windows` (V5, V6), the name the inbox and the UI already used.
- `ConversationDto` gives `replyWindowClosesAt`, not `lastIncomingAt`, so the 24-hour rule lives only in `Conversation`.
- The simulator mimics Meta's 24-hour error (131047). The plan had left that out.
- No WebSocket heartbeat: a dropped socket reconnects and catches up.

### Key files

| Service | Where |
|---|---|
| shared-events | `MessageSend`, `MessageSent`, `MessageStatus` |
| inbox-service | `conversation/ReplyService`, `ReplyRequest`, `Agent`, `MessageSentListener`, `MessageStatusListener`, `Message.statusChanged`, `Conversation.replyWindowClosesAt`; `live/InboxSockets`, `ConversationChanged`, `WebSocketConfig`; migrations V3, V4 |
| whatsapp-connector | `sending/OutgoingMessageService`, `MessageSendListener`, `SentMessages`; `webhook/StatusUpdateService`; `window/ReplyWindows`; `account/AccessTokens`; `tenancy/WorkspaceScope`; `meta/MetaGraphClient.sendText`; migrations V3 to V6 |
| gateway | `workspace/WorkspaceMembershipFilter` (`?workspace=` on `/ws/**`); `DnsConfig` (003's DNS bug, found during slice 1) |
| frontend | `inbox/composer.*`, `inbox/message-ticks.*`, `inbox/inbox-page.ts`, `inbox/inbox-display.ts` (`replyTimeLeft`); `live/live-updates.ts` |
| meta-simulator | `graph/GraphController` (send), `OutgoingMessage`, `AcceptedMessages`; `phone/Phone` and `ChatMessage` (statuses, read, 131047); `static/app.js` |

### Slice 1: reply from the inbox (2026-12-06)

- **shared-events:** `MessageSend` and `MessageSent`, as planned.
- **inbox-service** (`com.hatch.inbox.conversation`):
  - `V3__outgoing_messages.sql`: `wamid` nullable, plus `status`, `sent_by` and `sent_by_name`. `failure_reason` waits for slice 2, the first slice that writes it.
  - `ReplyService.send` is one transaction: check the text, return the stored reply if its ID is already there, refuse a closed window (`Conversation.isOpenForRepliesAt`, 24 hours after `last_incoming_at`), store the reply, move `last_message_at`, publish `message.send`.
  - `ReplyService.markSent` takes `message.sent` (via `MessageSentListener`, inside `WorkspaceScope`) and sets the `wamid` and SENT, forward-only (`Message.acceptedByMeta`).
  - `Agent.from(jwt)` takes the sender's name from the token's `name` claim, or `preferred_username` when Keycloak leaves `name` out.
  - The API answers 201 for a retry too, not 200 as planned: it's the same message either way, and one status keeps the controller to one line. An ID that already exists in *another* workspace fails the insert with a 500 rather than the planned 409. Only a broken or malicious client can hit that, and the answer reveals nothing.
  - No validation starter: `ReplyService.check` throws `InvalidReplyException` (400, message written for the agent). A closed window is `ReplyWindowClosedException` (409).
- **whatsapp-connector:**
  - `tenancy/WorkspaceScope`, a copy of inbox-service's, now checked first by `WorkspaceTenantResolver`.
  - `sending/`: `MessageSendListener` → `OutgoingMessageService.send`: skip if `sent_messages` has the message ID, else `MetaGraphClient.sendText` with `AccessTokens.of(phoneNumberId)` (the number's token, decrypted, looked up through `@TenantId`, so another workspace's number is "not connected"), store `SentMessage`, publish `message.sent`.
  - `sent_messages.wamid` is `NOT NULL`, not nullable as planned: a row only exists once Meta accepted the message, and slice 3's refusals never reach Meta.
  - Dedupe is check-then-insert, not insert-first like `processed_messages`: the listener takes one event at a time, and the primary key still stops a second row.
  - Listener retry (3 tries, 1 s then 2 s apart) and a dead-letter queue, as in inbox-service. **Until slice 2, every Meta error goes through that retry**, 4xx included, which breaks the "never retry 4xx" rule for now; the bubble then stays on "sending". Slice 2 turns Meta's refusals into `message.status` failed instead.
- **meta-simulator:** `POST /{version}/{phone-number-id}/messages`, text only, with Meta's error for a missing parameter (`(#100) The parameter … is required.`). `GraphController` now keeps only the version at class level, so each call names its own object (WABA or phone number). The pretend phone keeps the business's messages (`ChatMessage.Sender.BUSINESS`) and the page shows them on the left.
- **frontend** (`inbox/`):
  - `Composer`: Enter sends, Shift+Enter is a new line, cleared at once.
  - `MessageTicks`: clock, tick, two ticks, coloured ticks, warning, as inline SVG.
  - `InboxPage` keeps pending replies (`crypto.randomUUID()` as the ID) and shows them after the stored messages until a reload includes them. Same ID, so the bubble isn't redrawn. A refused reply stays, with the server's reason ("Not sent: …").
  - `ChatView` shows the sender's name and the ticks on outgoing bubbles.

### Slice 2: ticks and failures (2026-12-06)

- **shared-events:** `MessageStatus`, with the status as a nested enum (`SENT`, `DELIVERED`, `READ`, `FAILED`).
- **whatsapp-connector:**
  - `webhook/StatusUpdateService`: each `statuses[]` item finds its workspace through `NumberOwners`, then its message ID through `sending/SentMessages` (wamid → message ID, inside `WorkspaceScope`, so through `@TenantId`), and publishes `message.status`. Meta's statuses Hatch doesn't show (`deleted`, `warning`) are logged and skipped. A failed status's reason is Meta's `error_data.details`, else the error's title.
  - **The race from Risks, decided:** a status whose wamid isn't in `sent_messages` is logged and dropped, with a 200 to Meta. Meta reports statuses seconds after a send, while our commit follows Meta's answer within milliseconds. Answering 500 instead would make Meta retry for days for statuses of messages sent from outside Hatch with the same number. The cost of losing the race is one tick.
  - `OutgoingMessageService`: a 4xx from Meta (`MetaRejectedException`) publishes `message.status` FAILED with Meta's message. No answer or a 5xx is retried in code with Spring Framework 7's own `RetryTemplate` (no new dependency): 3 tries, 1 s then 2 s apart, then FAILED with "WhatsApp couldn't be reached…". Listener retry and the dead-letter queue are now only for our own failures (database, RabbitMQ, a number not connected in the workspace).
  - `MetaGraphClient` got timeouts (5 s to connect, 10 s to answer) on the same JDK `HttpClient` RestClient picked by default. Without them "Meta doesn't answer" could hang a listener for good.
- **inbox-service:** `V4__failure_reason.sql` (`TEXT`, since Meta decides the length). `Message.statusChanged` only moves forward (enum order); FAILED is final, and is ignored once the reply was delivered or read. `MessageStatusListener` → `ReplyService.statusChanged`, with its own queue and dead-letter queue. `MessageDto` gains `failureReason`. The message ID comes with the event, so a status that overtakes `message.sent` in the other queue still lands on the right reply.
- **meta-simulator:**
  - A business message now has a status (`ACCEPTED`, `SENT`, `DELIVERED`, `READ`, `FAILED`). After the Graph API answers, it sends `sent` a second later and `delivered` a second after that, as signed status webhooks shaped like Meta's. Delays run on `CompletableFuture.delayedExecutor`.
  - `read` goes out when the page has that customer's chat on screen (`POST /sim/api/chats/read`, called by the page's poll only while the tab is visible), and only for delivered messages.
  - **Changed from the plan's assumptions:** the simulator now does mimic Meta's 24-hour rule (error 131047, as a `failed` status). It's the realistic way to make a reply fail on staging, and slice 3 needs it anyway. Since the phone's history is in memory, a customer who wrote before the simulator restarted counts as never having written.
- **frontend:** nothing new was needed in the components (slice 1 already drew every status and the failure line). `failureReason` is now a required, nullable field, as the server sends it.

### Slice 3: the 24-hour window (2026-12-07)

- **whatsapp-connector** (`com.hatch.connector.window`):
  - `V4__customer_windows.sql`: one row per number and customer, with `last_incoming_at`. **Changed from the plan:** a UUID primary key plus `UNIQUE (phone_number_id, wa_id)`, not a composite key. Every entity here has a UUID ID, and a composite ID next to `@TenantId` is fiddly in Hibernate for no gain.
  - `CustomerWindows` (public): `customerWrote` (find, then insert or move forward) and `isOpen`, both through `@TenantId`. Not the native `ON CONFLICT` upsert the plan hinted at, because that would set `workspace_id` by hand. The cost: when a customer's first two messages arrive at the same instant, the second fails on the unique key. The insert is flushed before the publish, so that webhook answers 500 and Meta's retry finds the row.
  - Renamed at close, after the principles review: `ReplyWindow`, `ReplyWindows` and `reply_windows` (`V5__rename_customer_windows_to_reply_windows.sql`, which renames the table and its key, unique and check constraints, so their indexes too). V5 missed the five NOT NULL constraints, which Postgres 18 also names after the table: found on staging after the deploy, and renamed by `V6__rename_reply_windows_not_null_constraints.sql`. The names below and in Testing are the ones in use at the time.
  - `IncomingMessageService` now opens `WorkspaceScope` first and the transaction inside it (`TransactionTemplate`), since the window is workspace-scoped. The dedupe mark, the window and the publish stay in one transaction.
  - `OutgoingMessageService`: after the token lookup (a number not connected in the workspace is still our own failure, so it still dead-letters), a closed or missing window publishes `message.status` FAILED, worded like the inbox's 409. Nothing reaches Meta.
- **inbox-service:** **changed from the plan:** `ConversationDto` gains `replyWindowClosesAt` instead of `lastIncomingAt`, so the 24-hour rule lives in one place (`Conversation.replyWindowClosesAt`) and the browser only compares it with the clock.
- **frontend:** `replyTimeLeft` in `inbox-display.ts` gives whole hours, rounded down so it never promises too much, then minutes. The composer shows "Reply window: 5 hours left" above the box. Once the window has passed, the box is replaced by a card that says why. The countdown follows the page's 5-second refresh for now; slice 4 replaces that with a one-minute clock.

### Slice 4: live updates (2026-12-07)

- **inbox-service** (`com.hatch.inbox.live`), with the approved `spring-boot-starter-websocket`:
  - `InboxSockets` (a `TextWebSocketHandler` at `/ws/inbox`) keeps the open sockets per workspace, taken from `X-Workspace-Id` on the handshake. A socket without one is closed with 1008. Each socket is wrapped in `ConcurrentWebSocketSessionDecorator` (5 s, 64 KB), so a browser that stops reading is dropped instead of holding up the others.
  - Services publish `ConversationChanged(workspaceId, conversationId)` as a Spring application event inside their transaction: a stored incoming message, a queued reply, `message.sent`, `message.status`. `InboxSockets.push` is a `@TransactionalEventListener`, so it runs only after commit and the browser's reload finds the change. A failed push is logged and never thrown, because an exception after commit would make the RabbitMQ listener retry work that's already done.
  - The workspace comes from the event or the loaded conversation, not from the new conversation: `@TenantId` is only filled in at flush. `ConversationApiTests` built its events without a workspace, so its `store` helper now sets it, as the real listener has it.
  - `WebSocketConfig` allows any origin. The gateway rewrites `Host`, so Spring's same-origin check would refuse every browser. Cross-site sockets are stopped by the gateway's `SameSite=Lax` session cookie instead (decisions.md, 2026-12-07).
- **gateway:** `WorkspaceMembershipFilter` turns `?workspace=` on `/ws/**` into `X-Workspace-Id` before the usual check (a header the client did send wins). The route and `TokenRelay` were already there, and the token relay worked on the handshake as it is.
- **frontend:**
  - `live/LiveUpdates`: the app's one socket, to the current workspace (an `effect` on `WorkspaceService.currentId`). It emits `{ kind: 'conversation', conversationId }`, and `{ kind: 'catch-up' }` every time it opens, which also covers the gap between the page loading and the socket opening. After a drop it reconnects after 1 s, 2 s, 4 s… up to 30 s. A socket closed on purpose (workspace switch) is forgotten first, so its close isn't taken for a drop.
  - `InboxPage`: polling is gone. Any change reloads the list; the open chat reloads only for its own changes or a catch-up. A one-minute clock keeps "5 min ago" and the reply countdown moving.
  - No heartbeat. A socket a proxy closes for being quiet reconnects and catches up, which the restart check below shows works.

## Problems faced

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

### 2026-12-06: The SSH session dropped while the simulator was building
**Problem:** deploying the simulator to its server, `start.sh` was killed halfway through the Maven build with `Connection reset by peer`. The old simulator kept running, so nothing broke, but nothing was deployed either.
**Why:** the build runs in the foreground of the SSH session, takes a few minutes, and the connection to that server dropped. A killed session takes its foreground processes with it.
**What we did:** ran `start.sh` detached on the server (`nohup … > ~/meta-simulator/deploy.log &`) and followed the log. Worth doing every time; noted in the simulator's README.

### 2026-12-06: The principles hook only sees files written with the edit tools
**Problem:** Java files written through a shell heredoc got no principles check.
**Why:** the hook runs after Claude Code's Write and Edit tools, not after shell commands.
**What we did:** ran `node claude-kit/hooks/check-principles.mjs <folders>` by hand over every changed folder (118 files, 0 findings), and went back to the edit tools for code.

### 2026-12-06: The slice 1 deploy came up with platform and inbox unreachable
**Problem:** `deploy.mjs` timed out with `platform: 500` and `inbox: 500`, although every container was up and healthy.
**Why:** a gateway bug, not 005's: it cached the services' old Docker addresses for up to 10 minutes, and the redeploy had swapped platform-service's and inbox-service's. Logged and fixed under 003's Bugs fixed.
**What we did:** waited for the cache to expire so the Brave check could keep the existing session, then deployed the gateway fix.

### 2026-12-06: Restarting the simulator unsubscribed Sunny Side Bakery
**Problem:** after the simulator update, a message from the pretend phone showed "not delivered", and the delivery log said the WABA hadn't subscribed an app.
**Why:** the simulator keeps subscriptions in memory (a known risk above). Sending still works, because a send only needs the access token.
**What we did:** nothing in code. Connecting the number again in Hatch's Settings subscribes it again. The simulator's README says so after every update.

### 2026-12-07: A new conversation has no workspace until it's flushed
**Problem:** in slice 4, the push for a brand-new conversation needs its workspace, but the `Conversation` entity just created for it still had a null `workspaceId`.
**Why:** Hibernate fills in a `@TenantId` field only when the entity is flushed, not when it's created or passed to `save`.
**What we did:** `ConversationChanged` takes the workspace from the event being handled (or from a conversation loaded from the database), never from a new entity. `ConversationApiTests` had built its `message.received` events without a workspace, which the real listener never does, so its `store` helper now sets one. Noted as a gotcha in the inbox-service knowledge file.

### 2026-12-07: Four decisions entries lost their code words
**Problem:** found while closing the feature. In four `decisions.md` entries from this feature (2026-12-06 and 2026-12-07), every word that had been in backticks was missing: "a UUID () before posting it", "becomes  FAILED", "Spring Framework 7's own , no new dependency".
**Why:** they were appended through a shell heredoc without quotes, so the shell ran each backtick span as a command and put its (empty) output in its place. The same thing happened to the principles hook earlier in this feature: shell writes skip the tools that would have caught it.
**What we did:** restored the words from this file's implementation notes. Docs, like code, are written with the edit tools, never through a heredoc. A heredoc that can't be avoided gets a quoted delimiter (`<<'EOF'`).

### 2026-12-07: Renaming a table left five constraints with its old name
**Problem:** V5 renamed `customer_windows` to `reply_windows` with its primary key, unique and check constraints. On staging, `pg_constraint` still listed five `customer_windows_…_not_null` constraints.
**Why:** since Postgres 18, every NOT NULL is a named constraint too, named after the table when it was created. Renaming the table doesn't rename them.
**What we did:** V6 renames the five. V5 couldn't be edited, because staging had already applied it and Flyway would refuse the changed checksum. Next time a table is renamed, list its constraints first (`SELECT conname FROM pg_constraint WHERE conrelid = '<table>'::regclass`).

## Bugs fixed

Log these as they happen, newest last. `/bugfix` adds them for you.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

### 2026-12-07: Read ticks almost invisible on a reply bubble
**Symptom:** on staging, once Robin read a reply, its ticks nearly disappeared into the bubble. Dark mode, but light mode was weak too.
**Cause:** read ticks are `--robin`, which is chosen to stand out on the page's surfaces, while reply bubbles are yolk in both themes. Robin on yolk is 1.07:1 in dark mode and 2.88:1 in light, and the bubble's meta line fades it further with `opacity: 0.75`. Slice 1 drew read ticks, but nothing was read until slice 2.
**Fix:** a `--robin-on-yolk` token (`#00525a`, the same in both themes, like yolk) and one rule in `chat-view.scss` for read ticks on an outgoing bubble: 5.4:1, and 3.6:1 after the fade, above the 3:1 WCAG asks of graphics. Still clearly teal next to the brown sent ticks.
**Test:** none automated, since the test DOM doesn't compute real colours. Checked on staging after the deploy: the read ticks in Robin's chat compute to `rgb(0, 82, 90)` and show as dark teal on the yolk bubble.

## Testing

**Automated, slice 1:**

- inbox-service `ReplyTests` (8): sending state with the sender's name, `message.send` published, the same ID posted twice sends once, the conversation moves to the top, 409 after 24 hours, 400 for an empty reply, another workspace's conversation is a 404, `message.sent` marks it sent.
- whatsapp-connector `OutgoingMessageTests` (4) against `FakeMeta`: sends through Meta, announces the wamid, sends a repeated request once, and never sends from a number another workspace connected (dead-letters).
- meta-simulator `GraphApiTests`: 3 new tests for the send endpoint.
- frontend `inbox-page.spec` (5 new): the bubble shows at once, the POST carries ID, text and workspace, a 409 shows its reason, an empty reply isn't sent, sender and ticks show.
- Totals at the end of slice 1: inbox 25, connector 34, simulator 24, gateway 18, frontend 47.

**By hand on staging, slice 1 (Brave):**

- Replied to Robin Fields from the inbox. The bubble showed the clock and "Ahmad Nasser" at once, Robin's chat moved to the top as "just now", and one tick showed after the next poll.
- inbox-service logged `Queued reply 893d91a6…` at 17:47:47.871 and `accepted by Meta as wamid.vr3Dbw…` at 17:47:49.928. The connector logged `Sent message … as wamid.vr3Dbw…` in between.
- The simulator's pretend phone showed the reply on the business side, at 17:47:49.

**Automated, slice 2:**

- meta-simulator `StatusWebhookTests` (5): a reply reports sent then delivered, the status webhook is shaped like Meta's, an open chat marks delivered replies read, nothing is read before it reached the phone, a reply to a customer silent for 24 hours fails with 131047.
- whatsapp-connector `StatusUpdateTests` (4): publishes the status of a message Hatch sent, a failure carries Meta's own words, a status for a wamid Hatch didn't send is dropped, a status never reaches another workspace's message. `OutgoingMessageTests` (2 new): a 4xx from Meta becomes FAILED with Meta's reason; an unreachable Meta is tried three times, then FAILED.
- inbox-service `ReplyTests` (3 new): ticks follow Meta's statuses, a reply never moves backwards, a failed reply keeps its reason.
- frontend `inbox-page.spec` (2 new): read ticks, and the reason under a reply WhatsApp didn't deliver.
- Totals at the end of slice 2: simulator 29, connector 40, inbox 28, frontend 49. Principles check: 0 findings.

**By hand on staging, slice 2 (Brave and the simulator):**

- Replied "Your order is ready for pickup!" to Robin at 22:22:42 UTC. The simulator sent `sent` at 22:22:44 and `delivered` at 22:22:45, Hatch answered 200 to both, and the bubble showed two ticks.
- Opened Robin's chat on the pretend phone: `read` went out at 22:22:57, and the bubble switched to read ticks, which were nearly invisible (Bugs fixed, 2026-12-07). After the fix, redeployed and checked again.
- **Not shown on staging: a reply that Meta fails.** Robin had written at 22:21, so the window was open, as it should be. Lina is outside the window, but the inbox refuses that reply itself (slice 1's 409) before it reaches the connector. Getting a 131047 from the simulator needs a customer Hatch thinks wrote recently and the simulator doesn't, which only a simulator restart produces. Every hop of the failure is covered by the automated tests above instead. (Slice 3's check below shows a failed reply with its reason on staging after all, refused by the connector.)

**Automated, slice 3:**

- whatsapp-connector `OutgoingMessageTests` (2 new): refuses a message to a customer who hasn't written in 24 hours, and to one who never wrote, with `message.status` FAILED and nothing sent to Meta. The six existing tests now record that the customer wrote an hour ago. `IncomingMessageTests` (2 new): an incoming message opens the window in the workspace that owns the number; an older message arriving late doesn't move it back.
- inbox-service `ConversationApiTests` (1 new): the list says when the reply window closes.
- frontend: `inbox-display.spec` (6 new) for `replyTimeLeft` (hours rounded down, "1 hour", minutes, under a minute, closed, never wrote); `inbox-page.spec` (2 new): the countdown shows, and a closed window replaces the reply box with the reason.
- Totals at the end of slice 3: connector 44, inbox 29, frontend 57, simulator 29 (unchanged). Principles check: 0 findings.

**By hand on staging, slice 3 (Brave and the simulator), 2026-12-07 around 00:36 UTC:**

- Lina's chat (last message 2026-12-05): no reply box, and the "24-hour window has closed" card with the reason.
- Robin's chat (last message 2026-12-06 17:55 UTC): "Reply window: 17 hours left".
- Replied to Robin: the bubble showed "Not sent: It's been more than 24 hours…". The connector logged `Refused message 5c4c6c13…: the customer's 24-hour window … is closed`. That's the planned risk "Windows the connector never saw": Robin last wrote before `customer_windows` existed, so the inbox let the reply through and the connector refused it. It also shows a failed reply with its reason on staging, which slice 2 couldn't.
- Robin wrote again from the pretend phone (200). The composer then said "24 hours left", and the next reply went through: the connector logged sent, delivered and read within 3 seconds of sending.
- The laptop's clock ran 81 seconds behind the servers, so the countdown read "24 hours" for the first minute instead of 23. The countdown uses the browser's clock; a minute off is harmless here.
- Seen in passing, not slice 3's: Lina's list preview shows her first message while the chat ends with her second. Both have the same `sent_at` and, being from before migration V2, the same `stored_at` (V2 gave old rows the migration's time), so the tie is arbitrary. Newer messages don't tie.

**Automated, slice 4:**

- inbox-service `InboxSocketsTests` (3, real sockets against the running service, any bearer token accepted): a message received through RabbitMQ is pushed to its workspace's socket with the right conversation ID; another workspace's socket gets nothing; a socket without a workspace is closed with 1008.
- gateway `WorkspaceMembershipFilterTests` (3 new): `?workspace=` on `/ws/inbox` is checked and passed on as the header; a non-member gets 403; the parameter is ignored outside `/ws/**`.
- frontend: `live-updates.spec` (5) with a fake WebSocket: one socket to the current workspace, conversation changes passed on, catch-up on open, reconnect with growing waits, moving to a new workspace without a stray reconnect. `inbox-page.spec`: the polling test became three socket tests (reload list and open chat; list only for another chat; catch-up reloads both), and the failed-refresh test is driven by the socket.
- Totals at the end of slice 4: inbox 32, gateway 21, frontend 64, connector 44, simulator 29. Principles check: 0 findings.

**By hand on staging, slice 4 (Brave and the simulator), 2026-12-07 around 00:52 UTC:**

- Robin wrote "Is the shop open tomorrow?" on the pretend phone. It appeared in Brave's open chat **908 ms** after the click on Send, with no polling left in the page.
- Replied "Yes, from 7 until 2!". Ticks, timed from Enter: sending 6 ms, sent 0.6 s, delivered 2.7 s, read 3.3 s (the simulator waits a second before each of its own steps).
- Reconnect: stopped inbox-service, sent "Do you sell bagels?" from the phone (the connector answered 200 and RabbitMQ kept the event), then started it again. It started at 00:54:22.2, stored the message at 00:54:22.7, and Brave showed it about a second later without a reload. The "couldn't refresh" line from the outage cleared by itself.
- The risk "WebSocket through the reactive gateway" didn't bite: `TokenRelay` on the handshake, the query-parameter check, Caddy and the dev proxy all worked as configured.
- The session cookie on staging is `Secure; HttpOnly; SameSite=Lax`, which the origin decision relies on.
- The Chrome extension's network log doesn't list WebSocket handshakes, so the socket was proven by behaviour, not by the 101.

**Principles review at close, 2026-12-07** (`principles-reviewer`; the hook found nothing):

- Fixed: the reply's error is read through the typed `ProblemDetail` (moved to `shared/problem-detail.ts` from settings); `ReplyTests.neverMovesAReplyBackwards` split in two (a late FAILED after READ is its own test); the socket payload has a named type (`InboxPush`); the window-closed text is one constant in inbox-service (`ReplyWindowClosedException.FOR_THE_AGENT`); clearer names (`publishSent`, `publishFailed`, `receiveOnce`, `events` for the `RabbitTemplate`); the retry count is one constant; the simulator's read call warns when it fails instead of failing silently (reaches the simulator's server with its next deploy).
- Kept: `SentMessages` as a public class over a package-private repository, the same pattern as `NumberOwners`. `InboxPage` holds the pending replies; fine at its size, split out if it grows.
- Fixed after asking: the connector called the window `CustomerWindow` / `customer_windows`, while the inbox and the UI said "reply window". Now `ReplyWindow` / `reply_windows`, with migrations V5 and V6. The connector's 44 tests pass on them. On staging, Flyway is at V6, every constraint on `reply_windows` has the new name, the one existing window row is still there, and the connector starts with `ddl-auto: validate`, so the entity matches the renamed table.

**At close, 2026-12-07:** `./mvnw verify` over every module passes: gateway 21, platform-service 19, whatsapp-connector 44, flow-engine 1, inbox-service 32, meta-simulator 29. `npx ng test`: 64 in 9 files. After the review fixes, inbox-service has 33.

**Only checked by hand:** colours (the read ticks on a reply bubble), the simulator's page (plain JavaScript, no test setup), the WebSocket through Caddy and the real gateway on staging, and reconnecting after an inbox-service restart. Everything else above has an automated test.

## Decisions

Logged in `claude-kit/decisions.md`:

- 2026-12-06: A reply is sent once: the browser picks its ID, and each step dedupes on it
- 2026-12-06: Meta's refusals end a reply as failed; only our own failures are retried by the listener
- 2026-12-06: Status webhooks for a message Hatch didn't send are dropped with a 200
- 2026-12-07: The connector keeps its own 24-hour window per customer
- 2026-12-07: The inbox socket pushes conversation IDs only, and accepts any origin

## Follow-ups

- When disconnecting a number gets built, it must delete that number's `reply_windows` rows. Otherwise the next workspace to connect it can't record its customers' messages, because the unique key on `(phone_number_id, wa_id)` would collide with rows it can't see.
- Milestone 3: send a template from a closed chat to reopen it. The closed-window card is where that button goes.
- Milestone 4: `message.sent` gains what was sent and to whom, so the inbox can show bot messages it didn't create. Takeover and releasing a chat come with bots.
- More than one inbox-service instance needs a RabbitMQ fanout, so every instance pushes to its own sockets. One instance is fine for now.
- `sent_messages` grows by one row per reply, forever, like `processed_messages` (004's follow-up). Clean them up together; statuses stop coming a few days after a send.
- Mark customers' messages as read on WhatsApp (Meta's mark-as-read call) when an agent opens the chat, plus unread counts.
- Text replies only. Media, reactions and replying to a specific message are later.
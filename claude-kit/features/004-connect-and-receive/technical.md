# 004 Connect a number and receive messages: technical

> **Status:** done · **Services:** whatsapp-connector, inbox-service, shared-events, gateway (routes only), frontend, staging · **Started:** 2026-12-02 · **Done:** 2026-12-06
> Business side: [product.md](product.md)

## Summary

First half of milestone 2 (Live inbox).
- **Connect:** a workspace connects a WhatsApp Business number by entering its phone number ID, WhatsApp Business Account (WABA) ID and access token. whatsapp-connector checks them with Meta, stores the token encrypted, and subscribes Hatch's Meta app to the WABA.
- **Receive:** Meta's webhooks reach the connector on staging, which verifies the signature, drops duplicates, and publishes `message.received` with the right workspace.
- **Show:** inbox-service stores contacts, conversations and messages (its first workspace-scoped tables). The Angular inbox shows them, refreshing every few seconds.

Replies, live WebSocket updates, status ticks and the 24-hour window are feature 005.

## Plan

### Approach

- **One Meta app for all of Hatch (mine)**, like a Meta "Tech Provider". Its app secret and webhook verify token are platform secrets in the server's `.env` (`META_APP_SECRET`, `META_VERIFY_TOKEN`), not per workspace. Meta sends every subscribed WABA's webhooks to one URL: `https://62-83-135-66.sslip.io/webhooks/meta`.
- **Connecting a number (manual for now):** `POST /api/whatsapp/accounts` with phone number ID, WABA ID and access token. The connector then:
  1. Calls `GET /{phone-number-id}?fields=display_phone_number,verified_name` with the token, to prove the details are real and get the display number and name.
  2. Calls `POST /{waba-id}/subscribed_apps`, so Meta sends that WABA's webhooks to our app.
  3. Stores the account with the token encrypted.
  4. Publishes `account.connected`.

  The Graph API version is one config property.
- **Token encryption:** AES-256-GCM with a random IV per value. The key is `HATCH_ENCRYPTION_KEY`, generated into the server's `.env` like the other secrets, so it's never in git or the database. A small `TokenCipher` in the connector. It's the only service that holds WhatsApp tokens, as the secrets rule says.
- **Webhook in:**
  - `GET /webhooks/meta` answers Meta's verification: it echoes `hub.challenge` when `hub.verify_token` matches.
  - `POST /webhooks/meta` reads the **raw body bytes**, checks `X-Hub-Signature-256` (HMAC-SHA256 with the app secret, compared in constant time), then parses `entry[].changes[].value`.
  - For each `messages[]` item: skip it if its `wamid` is already in `processed_webhooks` (insert-first, unique key), find the workspace by `phone_number_id`, and publish `message.received`.
  - `statuses[]` are acknowledged and ignored until 005.
  - It always answers 200 quickly once the signature checks out, so Meta doesn't retry.
- **Tenancy outside a web request:**
  - Webhooks and RabbitMQ listeners have no `X-Workspace-Id`. The `@TenantId` resolver (copied from platform-service into the connector and inbox) gains a second source: a scoped "current workspace" that listeners set explicitly, `WorkspaceScope.run(workspaceId, work)`, checked before the request header.
  - The webhook's "which workspace owns this phone number" lookup is a deliberate cross-workspace read: a native SQL query, named as such, because Hibernate's tenant filter doesn't apply to native SQL. That's the one documented exception.
- **Events** (`shared-events`, `com.hatch.events`): `MessageReceived(eventId, workspaceId, occurredAt, wamid, phoneNumberId, contactWaId, contactName, type, text, sentAt)` and `AccountConnected(eventId, workspaceId, occurredAt, phoneNumberId, displayNumber, verifiedName)`. Both are published as JSON to `hatch.events` with the event name as routing key. inbox-service consumes `message.received` from the queue `inbox-service.message.received`, which has a dead-letter queue.
- **inbox-service:** Flyway V1 creates its first tables, all with `workspace_id` and `@TenantId`:
  - `contacts`: unique per workspace on `wa_id`, plus name.
  - `conversations`: one per contact per phone number, with `last_message_at` and `last_incoming_at` (needed for the 24-hour window in 005).
  - `messages`: direction, sender, unique `wamid`, type, text, `sent_at`.

  The listener runs inside `WorkspaceScope.run(event.workspaceId())` and is idempotent: a duplicate `wamid` is a no-op. REST:
  - `GET /api/inbox/conversations`: newest first, with the contact and a preview of the last message.
  - `GET /api/inbox/conversations/{id}/messages`.
- **Frontend:**
  - Settings gets "Connect your WhatsApp Business account": a form for the three fields, then a connected-number card. The token field is write-only and never shown again.
  - Inbox gets a conversation list (initials avatar, name or number, last message, "5 min ago") and a chat view with bubbles.
  - It polls every 5 seconds for now; 005 replaces this with WebSocket pushes.
- Rejected: storing webhooks and parsing them later from a queue (more moving parts for no gain at this volume); polling Meta for messages (there's no such API); Embedded Signup now (needs Meta app review and business verification).

### Changes per service

| Part | Change |
|---|---|
| whatsapp-connector | Webhook controller (verify + signature + parse), accounts API, Graph API client, `TokenCipher`, Flyway V1 (`whatsapp_accounts`, `processed_webhooks`), tenancy resolver + `WorkspaceScope`, event publishing |
| inbox-service | Flyway V1 (`contacts`, `conversations`, `messages`), `message.received` listener, conversations/messages API, tenancy resolver + `WorkspaceScope` |
| shared-events | First event records: `MessageReceived`, `AccountConnected` |
| gateway | No change: `/api/whatsapp/**`, `/api/inbox/**` and `/webhooks/meta` are already routed |
| frontend | Settings: connect form + connected card. Inbox: conversation list + chat view (polling) |
| staging | `META_APP_SECRET`, `META_VERIFY_TOKEN`, `HATCH_ENCRYPTION_KEY` in `~/hatch/.env` |

### Data

- **whatsapp-connector V1:**
  - `whatsapp_accounts`: id, `workspace_id` (`@TenantId`), unique `phone_number_id`, `waba_id`, `display_number`, `verified_name`, `access_token_encrypted`, `connected_at`.
  - `processed_webhooks`: `wamid` primary key, `received_at`. Not workspace-scoped: it's the dedupe log.
- **inbox-service V1:** `contacts`, `conversations` and `messages` as above, all with `workspace_id`.

### Events and APIs

- New events: `message.received`, `account.connected` (update `shared-events.md` straight away).
- Connector: `GET` and `POST /webhooks/meta`, `GET` and `POST /api/whatsapp/accounts`.
- Inbox: `GET /api/inbox/conversations`, `GET /api/inbox/conversations/{id}/messages`.

### Slices

1. [x] **Meta can reach Hatch.** Done 2026-12-02: a real message from my phone was verified on staging once the main app was published and subscribed to the WABA (see Problems faced).
   - `GET /webhooks/meta` verification and `POST` with signature checking. Signed messages are logged as "verified webhook: N messages" and nothing more.
   - Staging gets `META_VERIFY_TOKEN` (generated) and `META_APP_SECRET` (I add it myself).
   - Check: Meta's "Verify and save" succeeds; a WhatsApp message to the test number logs a verified webhook; a forged signature gets 401 and isn't processed.
2. [x] **Connect a number.** Done 2026-12-06: connected on staging through the simulator, token stored only as ciphertext, wrong details explained. The second-workspace check is covered by tests only (see Testing).
   - Encrypted `whatsapp_accounts`, `POST`/`GET /api/whatsapp/accounts` with Meta validation and WABA subscription.
   - Settings form and connected card.
   - Check: connect the test number on staging; the database holds only ciphertext; wrong details give a clear error; a second workspace doesn't see the account.
3. [x] **Messages arrive in inbox-service.** Done 2026-12-05: on staging, messages from the simulator's phone were stored in the inbox under the right workspace (see Testing).
   - The connector resolves the workspace, dedupes by `wamid` and publishes `message.received`.
   - inbox-service stores contact, conversation and message under the right workspace.
   - Check (tests): duplicates stored once, other workspaces see nothing. On staging, a message from my phone shows up in inbox's database.
4. [x] **The inbox screen.** Done 2026-12-06: a message from the simulator's phone showed up in the Hatch inbox on staging, in its own chat (see Testing).
   - Conversation list and chat view, polling every 5 seconds.
   - Non-text messages show "not supported yet".
   - Check: on staging, a message from my phone appears in the Hatch inbox within a few seconds, in the right conversation.

### Assumptions

- **One Meta app (mine) for all of Hatch.** Every connected number must be in a WABA that subscribes to it. That's what slice 2 does.
- **Manual connect** with phone number ID, WABA ID and access token. A System User token is recommended, because temporary tokens expire after about 24 hours.
- **Text messages only** for now. Anything else is stored with its type and shown as "not supported yet".
- **Contacts live in inbox-service** (from the open question in its knowledge file), keyed by WhatsApp ID (`wa_id`) per workspace.
- **Polling** in 004; WebSocket in 005.
- **Graph API version:** the newest stable one at build time, set in one config property.

### What I need to do (Meta, not code)

1. ✓ Create a Meta developer app with the WhatsApp product, or use an existing one. Meta gives a test phone number and a test WABA. (Done: app "hatch", business portfolio "Hatch Testing", test number claimed.)
2. ✓ Add my own phone as a test recipient (the test number can only message verified numbers).
3. Before slice 1's check, put the app secret into the server's `.env` myself (not through chat). Then, in the WhatsApp > Configuration page, set the webhook URL to `https://62-83-135-66.sslip.io/webhooks/meta`, enter the verify token from `.env`, and subscribe to the `messages` field.
4. **Use the main "hatch" app, not "hatch - Test1"**, for real traffic: the webhook, `META_APP_SECRET` and publishing all have to be on the same app. **Publish it** before expecting real messages: App settings > Basic > Privacy Policy URL (`https://62-83-135-66.sslip.io/privacy.html`), then Publish. Unpublished apps only get the dashboard's test webhooks. Business verification is *not* needed for this (see Problems faced).
5. Before slice 2: create a System User with a permanent token for the app (or use a temporary token for a first try).

### Risks

- **Meta setup is on me** and can take longer than the code, especially business and app settings.
- **The signature check must use the exact raw bytes** Meta sent. Reading the body as JSON first and re-serialising it breaks the HMAC.
- **Test number limits:** only a handful of verified recipient numbers, and temporary tokens expire after about 24 hours.
- **Losing `HATCH_ENCRYPTION_KEY`** makes stored tokens unreadable. Numbers would need reconnecting. Back up `.env` before any server rebuild.
- **Webhooks outside a request** need the explicit workspace scope. Forgetting it reads nothing (`NO_WORKSPACE`), which is safe but confusing. It's covered by tests.
- **Meta sends duplicates and out of order.** The `wamid` dedupe has to hold under concurrency (insert-first on a unique key, not check-then-insert).

## Implementation notes

### Slice 1: Meta can reach Hatch

- **Connector, `com.hatch.connector.webhook`:**
  - `MetaWebhookController`: `GET /webhooks/meta` echoes `hub.challenge` as text, or returns 403. `POST` takes the body as `byte[]` and returns 401 unless the signature checks out.
  - `MetaSignature`: HMAC-SHA256 of the raw bytes, compared with `MessageDigest.isEqual` (constant time).
  - `MetaWebhookService`: the verify-token check, plus parsing into `MetaWebhook` and logging "Verified webhook: N messages, M statuses".
  - `MetaWebhook`: records for `entry[].changes[].value.{messages,statuses}`, where missing lists become empty.
  - `MetaProperties`: `hatch.meta.app-secret` and `hatch.meta.verify-token`.
- **Missing secrets:** they default to empty (`${META_APP_SECRET:}`), never to a value in git. While one is empty, the matching call throws `IllegalStateException` naming the env var. An empty secret would otherwise make an HMAC anyone can compute.
- **Security:** `/webhooks/meta` is `permitAll` in the connector. The gateway already let it through without login or CSRF from 002; there's now a test for that.
- **Staging:**
  - `remote-deploy.sh` generates `META_VERIFY_TOKEN` and warns on every deploy while `META_APP_SECRET` is missing.
  - Compose passes both to the connector, empty by default.
- **Privacy page:** `frontend/public/privacy.html` is a static page at `/privacy.html`, styled with the same tokens and fonts. It's not an Angular route, because Meta's crawler doesn't run JavaScript.
- **Differs from the plan:** the plan said `/privacy`; it's `/privacy.html` so Caddy serves the file directly instead of falling back to the SPA.

### Slice 2: Connect a number

- **Connector, `com.hatch.connector.account`:**
  - `WhatsAppAccountController`: `GET /api/whatsapp/accounts` lists the workspace's numbers. `POST` connects one and requires `X-Workspace-Id`, so a number can never be saved outside a workspace.
  - `WhatsAppAccountService.connect`, in this order:
    1. Encrypt the token, so a missing key fails before anything changes at Meta.
    2. Find the number at Meta.
    3. Subscribe Hatch's app to the WABA.
    4. Save the account: an upsert by phone number ID within the workspace.
    5. Publish `account.connected`.

    The Meta calls happen outside any transaction.
  - `WhatsAppAccount` (`@TenantId`), `WhatsAppAccountRepository`, `WhatsAppAccountDto` (never includes the token, not even encrypted), and `ConnectAccountRequest` (strips pasted spaces; both IDs must be digits, which also keeps them safe in a Graph API path).
  - `TokenCipher`: AES-256-GCM with a random 12-byte IV per value, stored as base64(IV + ciphertext + tag). The key is `HATCH_ENCRYPTION_KEY` (64 hex characters). It's read on use, like the Meta secrets: while the key is missing, connecting fails with an error naming it, and the rest of the connector keeps working.
- **Connector, `com.hatch.connector.meta`:**
  - `MetaGraphClient` uses Spring's `RestClient` with Boot's `JsonMapper`. There's no `RestClient.Builder` bean without adding `spring-boot-starter-restclient`, so it calls `RestClient.builder()` directly.
  - A 4xx from Meta becomes `MetaRejectedException` carrying Meta's own `error.message`. A 5xx or a network failure stays a `RestClientException`.
  - `MetaProperties` moved here from `webhook` and gained `graph-url` and `graph-api-version` (`v27.0`).
- **Connector, the rest:**
  - `tenancy/WorkspaceTenantResolver` is a copy of platform-service's. `WorkspaceScope` for webhooks waits for slice 3.
  - `ApiExceptionHandler` is the connector's one handler, answering with `ProblemDetail`: 400 when Meta rejects the details, 409 when the number belongs to another workspace, 502 when Meta is unreachable. The `detail` is written for the customer, because the frontend shows it.
  - `MessagingConfig` now has a `JacksonJsonMessageConverter`, so events go out as JSON.
- **Flyway V1** `whatsapp_accounts`:
  - `phone_number_id` is unique across all workspaces.
  - `workspace_id` has no foreign key, because workspaces live in platform-service. A check refuses the all-zero "no workspace" ID instead.
- **shared-events:** `AccountConnected(eventId, workspaceId, occurredAt, phoneNumberId, displayNumber, verifiedName)` with `ROUTING_KEY = "account.connected"`. It's published on every connect, including reconnects. Nobody listens yet.
- **Frontend, `src/app/settings/`:**
  - `SettingsPage` replaces the Settings placeholder. While no number is connected, the connect form is the empty state, with the egg mascot. Once one is, it shows a card per number (initials avatar, verified name, display number, "Connected" pill) and a "Connect another number" button.
  - Connecting shows "Your number is connected 🐣" with the chick hopping, and the token is cleared from the page straight away.
  - Errors show the connector's `detail`.
  - `WhatsAppAccountsService` loads the list with `httpResource`, with the workspace ID in the request, so switching workspace reloads it.
- **Staging:**
  - `remote-deploy.sh`'s `ensure_secret` takes an optional length, and generates `HATCH_ENCRYPTION_KEY` with 32 bytes.
  - Compose passes it to the connector only.
- **Differs from the plan:**
  - The plan checked the number with `GET /{phone-number-id}`. Instead, the connector looks the number up in `GET /{waba-id}/phone_numbers`. That one call proves the token, the WABA and the number belong together. With the plan's call, a number from a different WABA would connect fine but never get its webhooks, because the subscription would be on the wrong WABA.
  - `processed_webhooks` moves to slice 3 (a V2 migration), where it's first used.
  - The connect form lives in Settings. The onboarding checklist comes later (milestone 6).

### Slice 3: Messages arrive in inbox-service

- **shared-events:** `MessageReceived(eventId, workspaceId, occurredAt, wamid, phoneNumberId, contactWaId, contactName, type, text, sentAt)` with `ROUTING_KEY = "message.received"`. `sentAt` is Meta's timestamp. `text` is null for anything but text.
- **Connector, `com.hatch.connector.webhook`:**
  - `MetaWebhook` now also reads `metadata.phone_number_id`, `contacts[]` (profile name and `wa_id`) and each message's `from`, `timestamp` and `text.body`, and flattens everything into `IncomingMessage`s. A value with messages but no metadata fails loudly.
  - `IncomingMessageService.receive` handles one message in one transaction:
    1. Find the workspace that owns the number. If none does, log it and drop it.
    2. Mark the `wamid` processed. If it already was, log it and skip it.
    3. Publish `message.received`.

    If publishing fails, the mark rolls back, the webhook answers 500 and Meta retries. If the commit fails after publishing, Meta's retry publishes it again, and inbox-service dedupes it.
  - `ProcessedMessages.markProcessed`: `INSERT ... ON CONFLICT (wamid) DO NOTHING` through `JdbcTemplate`. One row inserted means it's the first copy. A concurrent copy waits on the key, then inserts nothing.
  - The work happens before the webhook answers. It's a lookup, an insert and a publish, so it takes milliseconds.
- **Connector, `com.hatch.connector.account`:** `NumberOwners.workspaceOf(phoneNumberId)` calls `WhatsAppAccountRepository.findWorkspaceIdAcrossWorkspaces`. That's a native query, named so, because Hibernate's `@TenantId` filter skips native SQL. It's the only read that crosses workspaces.
- **Connector Flyway V2:** `processed_messages` (`wamid` primary key, `received_at`).
- **inbox-service:**
  - Flyway V1 creates `contacts`, `conversations` and `messages`, each with `workspace_id` and the same "no workspace" check as the connector's table.
  - `tenancy/WorkspaceTenantResolver` is the connector's copy plus `WorkspaceScope`, a Java 25 `ScopedValue`, which it checks before the header.
  - `messaging/MessagingConfig`:
    - Declares the queue `inbox-service.message.received`, bound to `message.received`, which dead-letters through the default exchange to `inbox-service.message.received.dlq`.
    - Adds the JSON converter.

    `application.yml` turns on listener retry: 3 tries, 1 second apart, then reject without requeueing.
  - `conversation` package:
    - Entities `Contact`, `Conversation` and `Message`, all with `@TenantId`, plus their repositories.
    - `MessageReceivedListener` runs `IncomingMessageService.store` inside `WorkspaceScope.run(event.workspaceId())`. The service is `@Transactional`, not the listener, so the session opens inside the scope.
  - `store` is idempotent by `wamid` (`existsByWamid`, backed by the unique key). It finds or creates the contact (keeping the newest profile name) and the conversation, then moves the conversation's times forward only.
- **Differs from the plan:**
  - The dedupe table is `processed_messages`, not `processed_webhooks`. It holds message IDs, and statuses (005) can't share it, because one message gets several statuses under the same `wamid`.
  - `WorkspaceScope` is only in inbox-service for now. The connector's webhook touches no workspace-scoped entity (the owner lookup is the named native query), so it doesn't need one yet. It comes with the `message.send` listener in 005.
  - `messages` has `direction` but no `sender` yet. Every message so far comes from the contact; 005 adds who sent an outgoing one (an agent or the bot).
  - No `processed_events` table in inbox-service. `wamid` on `messages` is a better dedupe key than the event ID, because a Meta retry after a failed commit arrives as a new event with the same `wamid`.

### Slice 4: The inbox screen

- **inbox-service Flyway V2:** `messages.stored_at` (when inbox-service stored the message, set in `Message`'s constructor), the tiebreaker for Meta's whole-second `sent_at`. Rows already there got the migration's time. The index is now `(conversation_id, sent_at, stored_at)`.
- **inbox-service, `conversation` package:**
  - `ConversationController`:
    - `GET /api/inbox/conversations`: every conversation, newest first, with its contact and last message.
    - `GET /api/inbox/conversations/{id}/messages`: the history, oldest first.
  - `ConversationService` (read-only transactions) maps to `ConversationDto(id, contactWaId, contactName, phoneNumberId, lastMessage)` and `MessageDto(id, direction, type, text, sentAt)`.
  - `MessageRepository.findLastMessageOfEachConversation` builds the whole list in one HQL query: each conversation's newest message (a correlated subquery with `limit 1`), with its conversation and contact fetched, ordered by the conversation's `last_message_at` (its index). `findHistoryOf` orders by `sent_at`, then `stored_at`.
  - Another workspace's conversation isn't found, because `existsById` runs through the `@TenantId` filter. That's `ConversationNotFoundException`, which `ApiExceptionHandler` (inbox-service's first) turns into a 404.
  - No paging yet: the whole list and the whole history. Fine at this size; paging comes when inboxes get long.
- **Frontend, `src/app/inbox/`:**
  - `InboxPage`:
    - Chats on the left, the open chat on the right. On phones they take turns, with a back button.
    - Polls both resources every 5 seconds (`INBOX_REFRESH_MS`) with `reload()`, which keeps the current value while it loads, so nothing flickers.
    - A failed refresh keeps the last list on screen (`linkedSignal`) and shows a banner.
    - While there are no chats, the egg mascot and a link to Settings.
  - `ChatView`: bubbles (customer left, us right), day dividers, and times. Non-text messages say what they are ("📷 Photo · not supported yet"). It scrolls to the bottom only when the last message changes, not on every poll.
  - `ContactAvatar`: initials, or the number's last two digits when there's no profile name, in one of four colours picked from the number.
  - `inbox-display.ts`: plain functions for the contact's label, previews and "5 min ago".
  - `InboxService.messages` takes a signal of the conversation ID, not the conversation. Each poll makes new conversation objects, and a new object would restart the messages request every 5 seconds.
  - The read-only chat says replying comes next (005).
- **Differs from the plan:** `stored_at` is new. The plan didn't know Meta's timestamps tie, which slice 3's staging check found.

## Problems faced

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

### 2026-12-02: "Meta won't let me send without business verification"
**Problem:** After creating the Meta app and claiming the test number, it looked like nothing could be sent until the business was verified, and I have no registered business.
**Why:** Two separate things were mixed up.
- Business verification is optional. Meta's own setup page says "Optional but recommended". It unlocks the display name in chats, higher limits and up to 20 numbers. The test number works without it, to up to five verified recipients.
- The real gaps were that no access token had been generated yet, so "Send message" stayed disabled, and the app is **unpublished**. Meta now only delivers the dashboard's test webhooks to unpublished apps, so a real message from my phone would never reach `/webhooks/meta`.

**What we did:** Kept the plan. I'll generate a token on Step 1 to send a test template, and publish the app before slice 1's real-message check. Publishing needs a Privacy Policy URL; the `whatsapp_business_*` permissions are at standard access ("Ready for testing"), so no App Review or business verification is required. Lesson: Meta's dashboard "Test" button only proves the endpoint is reachable, not that real events will arrive.

### 2026-12-02: Tests with a real server hit the Windows loopback problem
**Problem:** The first test that starts a real Tomcat (`MetaWebhookWithoutAppSecretTests`) failed with "Unable to establish loopback connection". It's the same Windows problem `run-all.mjs` already works around.
**Why:** Java's NIO opens a Unix-domain socket in Temp for its selector, and that fails on this machine. Surefire runs tests in a forked JVM, which doesn't get the flag passed to Maven itself.
**What we did:** `services/pom.xml` sets `argLine` to `"-Djdk.net.unixdomain.tmpdir=${project.build.directory}"`, so every module's tests get it. The quotes matter: unquoted, the space in "Ahmad Nasser" split the path and the forked JVM wouldn't start.

### 2026-12-02: Webhook set up on Meta's test app, which can never get real messages
**Problem:** I configured the webhook on "hatch - Test1", Meta's test copy of the app. "Verify and save" passed, but messages from my phone never arrived. Our logs showed nothing, because refused and rejected webhooks weren't logged.
**Why:**
- Test apps can't be published, and unpublished apps only get the dashboard's test webhooks.
- A test app also has its **own app secret**. The secret in `.env` is Test1's, so webhooks from the main "hatch" app would fail the signature check.

**What we did:**
- Proved the path with Meta's dashboard "Test" for `messages`, which reached the connector and logged a verified webhook.
- The connector now logs refused verifications and rejected signatures. The rejection message asks whether the webhook came from another Meta app.
- Decision: real traffic goes through the main "hatch" app only. Before slice 3's check:
  1. Configure the webhook on the main app.
  2. Replace `META_APP_SECRET` with the main app's secret.
  3. Publish the main app.
- Seen in Meta's sample: contacts and messages can carry `user_id` / `from_user_id` (business-scoped user IDs, for WhatsApp usernames), next to `wa_id`. Slice 3 has to decide what a Contact is keyed by.
- **Outcome (2026-12-02):** I set the Privacy Policy URL and the webhook on the main app ("Meta verified the webhook URL" in our log) and published it. Meta switched it to live mode with **no business verification**. Its verification dialog ("We couldn't find your business. Upload documents…") only appears if you start the optional Step 3 yourself.

### 2026-12-02: Published app, verified webhook, still no real messages
**Problem:** With the main app published, its webhook verified and `messages` subscribed, a message from my phone still never reached staging. Step 1's "Check test webhooks" panel showed Meta had created the event (my `wa_id`, our phone number ID), but no request reached Caddy, the gateway or the connector.
**Why:** Meta only sends a WhatsApp Business Account's events to apps **subscribed to that WABA** (`/{WABA_ID}/subscribed_apps`). That's separate from the app's own webhook fields. The test WABA wasn't subscribed to the main app.
**What we did:** I listed the subscriptions with a temporary token from the dashboard, then subscribed the app with `POST /{WABA_ID}/subscribed_apps`. The next message arrived and was verified. This confirms slice 2's plan: connecting a number must call `subscribed_apps`, or that number's messages never reach Hatch.

### 2026-12-05: A test queue disappeared after its first message
**Problem:** `publishesAMessageMetaSendsTwiceOnlyOnce` failed with `NOT_FOUND - no queue 'amq.gen-…'` on its second `rabbit.receive`.
**Why:** `AmqpAdmin.declareQueue()` makes an auto-delete queue. `RabbitTemplate.receive(queue, timeout)` subscribes and then unsubscribes, and RabbitMQ deletes an auto-delete queue when its last consumer leaves. Slice 2's test only received once, so it never noticed.
**What we did:** The test declares an exclusive queue that isn't auto-delete. It goes away when the test's connection closes. Noted in `shared-events.md` under Gotchas.

## Bugs fixed

Log these as they happen, newest last. `/bugfix` adds them for you.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

### 2026-12-02: A webhook that crashed looked like a forged one (401 instead of 500)
**Symptom:** On staging, before `META_APP_SECRET` was set, every `POST /webhooks/meta` answered 401, the same as a bad signature. The connector's log showed the real problem: "META_APP_SECRET is not set".
**Cause:** On an exception, Tomcat forwards to `/error` (the error dispatch). Spring Security checks that dispatch too, and a webhook carries no token, so the error page itself was refused with 401. The real 500 never got out. MockMvc doesn't do the error dispatch, which is why the MockMvc tests didn't catch it.
**Fix:** the connector lets error dispatches through (`dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()`). Requests themselves are still checked as before.
**Test:** `MetaWebhookWithoutAppSecretTests` starts a real server and expects 500. Without the fix it fails with "expected: 500 but was: 401".

### 2026-12-03: The Meta secrets were also handed to `postgres-setup`
**Symptom:** Found while adding `HATCH_ENCRYPTION_KEY` to Compose: `META_APP_SECRET` and `META_VERIFY_TOKEN` were in the environment of the one-shot `postgres-setup` container as well as the connector's. Nothing broke, but it breaks the rule that only the service that uses a secret holds it.
**Cause:** In slice 1, the edit that added them went after the `CONNECTOR_DB_PASSWORD` line, and that line exists in both services.
**Fix:** Removed them from `postgres-setup`. `HATCH_ENCRYPTION_KEY` went into the connector's block only.
**Test:** none automated (it's Compose config). On staging, `docker inspect` of `postgres-setup` shows no `META_*` or `HATCH_ENCRYPTION_KEY`.

### 2026-12-10: Meta refusing a token showed as "Couldn't reach Meta"
**Symptom:** found during 009's real-Meta check. Connecting a number on staging, newly pointed back at real Meta, answered 502 "Couldn't reach Meta just now". The connector logged `UnknownContentTypeException: … no suitable HttpMessageConverter found for … MetaGraphClient$ErrorResponse and content type [text/javascript;charset=UTF-8]`.
**Cause:** Meta labels some errors, a refused access token among them, `text/javascript`, though the body is the usual JSON. `MetaGraphClient`'s JSON converter only took `application/json`, so reading Meta's reason threw a `RestClientException`, the kind the connector treats as "Meta is unreachable". `FakeMeta` labelled every answer `application/json`, so no test saw it.
**Fix:** `MetaGraphClient`'s converter also accepts `text/javascript` (`META_JSON_TYPES`), so Meta's own reason reaches the user as a 400. `FakeMeta` now labels its token errors (invalid and expired) `text/javascript`, like Meta.
**Test:** `WhatsAppAccountTests.explainsWhenMetaRejectsTheToken` and `TemplateTests.explainsWhatToDoWhenMetaRefusesTheToken`. With `FakeMeta` answering like Meta, both failed with "Status expected:<400> but was:<502>" before the fix, and pass after it.

## Testing

### Slice 1

- **Automated:**
  - `MetaWebhookTests` (6): echoes the challenge for the right token; 403 for a wrong one; accepts a correctly signed webhook and logs "Verified webhook: 1 messages, 0 statuses"; 401 for a forged signature (and nothing is logged as verified), for a body changed after signing, and for no signature.
  - `MetaSignatureTests`: refuses to check anything without an app secret.
  - `MetaWebhookWithoutAppSecretTests`: real server, 500 when the secret is missing.
  - Gateway `LoginTests.letsMetaWebhooksThroughWithoutLoginOrCsrf`.
  - All 48 backend tests pass.
- **On staging (2026-12-02):**
  - `/privacy.html` returns 200 with the policy.
  - The handshake echoes the challenge with the real token (run on the server, so the token never left it) and returns 403 with a wrong one.
  - Forged and unsigned POSTs are refused.
  - With `META_APP_SECRET` unset, POST returns 500, and every deploy prints a warning.
- **With Meta (2026-12-02):** "Verify and save" passed for the Test1 app with `messages` subscribed. Meta's dashboard "Test" for `messages` reached staging and logged `Verified webhook: 1 messages, 0 statuses`. So Meta → Caddy → gateway → connector, the signature check and the parsing all work.
- **Real message (2026-12-02):** a WhatsApp message from my phone to the test number reached staging and logged `Verified webhook: 1 messages, 0 statuses`. That needed the main app published *and* subscribed to the WABA.

### Slice 2

- **Automated:**
  - `WhatsAppAccountTests` (12), against a fake Meta Graph API (a JDK `HttpServer` on a random port):
    - connects a number Meta confirms, and the response never contains the token;
    - subscribes Hatch to the WABA;
    - stores the token only encrypted, and it decrypts back;
    - 400 with Meta's own message for a bad token;
    - 400 for a number from another WABA (and no subscription is made);
    - 400 for IDs that aren't digits;
    - 400 without a workspace;
    - 502 when Meta is unreachable;
    - a number is listed only in its own workspace;
    - 409 for a number taken by another workspace;
    - connecting again keeps one account;
    - `account.connected` arrives on RabbitMQ as JSON with the right workspace.
  - `TokenCipherTests` (5): round trip, a different ciphertext each time, another key can't read it, refuses without a key, refuses a short key.
  - `SettingsPage` spec (6): form as the empty state, cards instead of the form, the workspace header and a reload on workspace switch, the POST body plus celebration, Meta's message on a 400, and connect disabled with a hint for non-digit IDs.
  - All 65 backend and 28 frontend tests pass. No token appears in the test logs.
- **On staging (2026-12-03):**
  - Deployed and everything is UP.
  - `HATCH_ENCRYPTION_KEY` was generated (64 hex characters), and only the connector has it.
  - Flyway applied V1.
  - `postgres-setup` no longer gets any `META_*` or encryption key.
- **On staging, with the Meta simulator (2026-12-05 and 06):**
  - I connected Sunny Side Bakery from Settings on 2026-12-05. Its card shows the verified name, the display number and "Connected". Its messages reach the inbox (slices 3 and 4).
  - `whatsapp_accounts` holds one row, for that workspace. The token is 72 base64 characters: a 12-byte IV, 25 bytes of ciphertext (the simulator's token is 25 characters) and a 16-byte GCM tag. The plain token isn't in the row, and it isn't anywhere in the logs of any service.
  - Wrong details (made-up IDs and a dummy token) show "Meta didn't accept these details: Invalid OAuth access token - Cannot parse access token". The simulator answered the way Meta does, and the connector passed its message on. Nothing was saved, and the dummy token isn't in the logs.
  - **Not checked on staging:** a second workspace not seeing the account. Staging has one workspace, and a second one needs a second Keycloak user. Covered by `WhatsAppAccountTests`: a number is listed only in its own workspace, and another workspace gets 409 for it.

### Slice 3

- **Automated:**
  - Connector `IncomingMessageTests` (3), through the real webhook endpoint with a signed body:
    - publishes `message.received` for the workspace that owns the number, with the `wamid`, number, sender, name, type, text and Meta's timestamp;
    - publishes a message Meta sends twice only once;
    - drops a message for a number no workspace connected, and says so in the log.
  - inbox-service `IncomingMessageTests` (7), with events published to RabbitMQ:
    - stores the message with its contact and conversation under its workspace;
    - stores an event delivered twice once;
    - keeps a customer's messages to one number in one conversation;
    - keeps the newest time when messages arrive out of order;
    - shows a workspace only its own conversations (through the repositories, in another workspace's scope);
    - makes the same customer messaging two workspaces two contacts;
    - moves an event it can't store (no workspace) to the dead-letter queue after 3 tries.
  - Connector 29 and inbox-service 8 tests pass.
- **On staging, with the Meta simulator (2026-12-05):**
  - The first deploy failed when SSH dropped mid-build ("Connection reset by peer"). The old containers kept running, and a second deploy went through with everything UP.
  - Flyway applied connector V2 and inbox V1. RabbitMQ shows `inbox-service.message.received` with its dead-letter arguments and one consumer, plus an empty `.dlq`.
  - Two messages from a pretend customer to Sunny Side Bakery on the simulator's phone: both webhooks answered 200. The connector logged "Published message" for each. inbox-service logged "Stored message" for each, into one contact (`wa_id` and name) and one conversation, under the workspace that connected the number.
  - **Found:** Meta's timestamps are whole seconds, so both messages, sent a moment apart, have the same `sent_at`. Ordering by `sent_at` alone can show them in the wrong order. Slice 4 needs a tiebreaker for the chat view.

### Slice 4

- **Automated:**
  - inbox-service `ConversationApiTests` (9), through MockMvc with a token and the workspace header:
    - lists conversations newest first;
    - previews the newest message even when it arrived first;
    - shows the contact's profile name and the number it wrote to;
    - lists a conversation's messages oldest first;
    - orders messages sent in the same second by arrival;
    - sends a non-text message with its type and no text;
    - shows a workspace no other workspace's conversations;
    - 404 for another workspace's conversation;
    - 401 without a token.
  - `InboxPage` spec (6): the empty state links to Settings; the request carries the workspace; the list shows the contact and a preview; opening a chat shows its messages in order, with a photo as "not supported yet"; it asks again every 5 seconds; a failed refresh keeps the list and shows the banner.
  - `inbox-display` spec (8): "just now", minutes, hours, then a date; a contact without a name shows as their number, with the last two digits as an avatar; previews for text and for a type with no label.
  - inbox-service 17 and frontend 42 tests pass.
- **On staging (2026-12-06):**
  - Deployed with everything UP, and Flyway applied inbox V2.
  - `/api/inbox/conversations` without a login answers 401, and the new inbox is in the served bundle.
  - The two messages from slice 3's check tie exactly: the same `sent_at`, and V2 gave both the migration's time as `stored_at`. Nothing recorded their arrival order, so only rows from before V2 can tie like this. New ones get their real time.
  - I sent "helloo" from a new pretend customer, Robin Fields, on the simulator's phone. The connector published it and inbox-service stored it in the same second (13:18:25 UTC).
  - In Brave, signed in to the workspace that connected Sunny Side Bakery:
    - Robin Fields is at the top of the list ("just now"), above Lina Haddad.
    - Opening Robin's chat shows the message under a "Sunday 6 December" divider, at 15:18 local time.
    - Lina's chat shows both messages under Saturday's divider.
    - The network log shows `/api/inbox/conversations` every 5 seconds, all 200, and "just now" turned into "3 min ago" without a reload.
  - **Found, fixed:**
    - Brave was still running an earlier deploy's bundle, so the first look showed old styles. Two staging bugs were behind it, both logged in 003's Bugs fixed: `index.html` was served without `Cache-Control`, and a Caddyfile-only change never reached the running Caddy.
    - In dark mode, the open chat's background was the page colour (`--mist`), so the inbox card looked cut in half. The chat area is now `--surface-sunken`.
  - **Seen, left as is:** Lina's preview shows "Hi! Do you have croissants today?", but her chat ends with "And can I pick them up at 8?". That's the V2 tie above: with the same `sent_at` and `stored_at`, the list's "newest" and the chat's order each pick one. Only those two old rows are affected.

### At feature-done (2026-12-06)

- All 106 backend tests (six modules, `./mvnw verify`) and 42 frontend tests pass, after the principles review's fixes.
- Checked by hand only, on staging: Meta's real webhooks (slice 1), the simulator end to end (slices 2 to 4), and how the inbox looks in Brave, light and dark.
- Not checked on staging: a second workspace's view (see slice 2).

## Decisions

Logged in `claude-kit/decisions.md`:

- 2026-12-02: One Meta app for all of Hatch; its app secret and verify token are platform secrets
- 2026-12-02: The privacy policy is a static page
- 2026-12-03: WhatsApp access tokens are encrypted with AES-256-GCM, with the key in the server's `.env`
- 2026-12-03: A WhatsApp number belongs to exactly one workspace

- 2026-12-05: Work outside a web request gets its workspace from `WorkspaceScope`; the only cross-workspace read is a named native query
- 2026-12-05: Contacts live in inbox-service, keyed by WhatsApp ID per workspace
- 2026-12-06: Messages are ordered by Meta's time, with ties broken by when Hatch stored them

## Follow-ups

- 005 Live chat and replies: WebSocket push (with the workspace as a query parameter, checked by the gateway), replies through `message.send` and `message.sent`, status ticks from `message.status`, and the 24-hour window in the composer and the connector.
- Pictures, voice notes and documents (download media with the token).
- Embedded Signup for one-click connecting.
- Disconnect and replace a number.
- Paging for the inbox list and a chat's history, plus unread counts. Both endpoints return everything for now.
- Clean up `processed_messages`: it grows by one row per message, forever. Meta stops retrying a webhook after a few days, so rows older than about a week can go.
- Check on staging that a second workspace doesn't see another's number and chats, once a second user exists. Tests cover it today.
- The inbox is capped by the shell's 1040px content width. A messaging screen could use the full width on big screens.

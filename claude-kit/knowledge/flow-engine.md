# flow-engine

> **Status:** on staging: keeps each published flow version and answers keyword triggers (009); runs that wait for an answer, with Ask question, Condition, Set variable and Parse steps and `{{vars.*}}` (010); Send template, Buttons and List, and waiting for a tap on a choice or a template's quick reply (011); Hand over, the team's chats and Delay (012); the Webhook step, values kept from its answer and signed calls (013); `flow.run.completed` when a run finishes (014) · **Base package:** `com.hatch.engine` · **Port:** 8083 · **Database:** `engine`
> Loaded automatically when working in `services/flow-engine/`. Keep it short and true. Run `/sync-knowledge flow-engine` if it drifts from the code.

## What it does

Runs the chatbots. When a message comes in, it decides whether a flow should start or continue. It then runs the flow step by step and keeps track of where each contact is. It also calls the business's own systems from Webhook steps (013).

## What it owns

- The `engine` database and its Postgres user. No other service's user can connect to it.
- `flow_versions` (workspace-scoped, `flow/`): its own copy of every published version, from `flow.published`: flow ID, version, name, definition (JSONB), `published_at` and `live`. `UNIQUE (workspace_id, flow_id, version)`.
- `flow_runs` (workspace-scoped, `run/`): one per started run, with its exact version (foreign key), number, contact, the `wamid` that started it, status (`RUNNING`, `WAITING`, `COMPLETED`, `FAILED`, `CANCELLED`, `EXPIRED`), failure reason, `variables` (JSONB, name → text), and `waiting_node_id` and `waiting_since` while it waits (010, `V3`). Since 012 (`V5`): `wake_at` while it sleeps on a Delay (with the partial index `flow_runs_due`), and `contact_name`, kept from the message that started it. A partial unique index, `flow_runs_one_active_per_contact`, allows one `RUNNING` or `WAITING` run per workspace, number and contact.
- `paused_conversations` (workspace-scoped, `pause/`, 012, `V4`): per number and contact, whether the team has the chat, and `changed_at`, the time of the change that set it. Never deleted: handing back sets `paused = false`.
- `processed_messages` (`run/`): every `wamid` already handled, for dedupe. Not workspace-scoped, as in the connector.
- `webhook_secrets` (workspace-scoped, `secret/`, 013, `V6`): one per workspace, made on first use: the secret that signs its Webhook calls, encrypted with AES-256-GCM (`SecretCipher`, key `ENGINE_ENCRYPTION_KEY`), `created_at` and `rotated_at`.
- Planned: `run_steps` (a log of every step a run executed).

## Talks to

**Listens to** (each with its own queue and `.dlq`):

- `flow.published` (`flow-engine.flow.published`): stores the version.
- `flow.unpublished` (`flow-engine.flow.unpublished`): sets the flow's versions not live.
- `message.received` (`flow-engine.message.received`): matches and runs a flow.
- `conversation.taken_over` (`flow-engine.conversation.taken_over`): pauses the chat and cancels the contact's waiting run (`TeamChats`, 012).
- `conversation.handed_back` (`flow-engine.conversation.handed_back`): unpauses the chat (012).

**Publishes:** `message.send` with `sender: BOT`, one per step that sends (`OutgoingMessages`), inside the message's transaction: type `text` (Send message, Ask question), `template` (Send template, 011) or `interactive` (Buttons and List, 011). `conversation.handed_over` when a run reaches Hand over (`HandOverStep`, 012), in the same transaction. `flow.run.completed` when a run reaches the end of its flow (`FlowRunner.announceCompleted`, 014), in the same transaction. Planned: `flow.run.started`, `flow.run.failed`.

**REST endpoints** (through the gateway's `/api/connections/**` and `/api/runs/**` route, `X-Workspace-Id` required):

- `GET /api/connections/webhook-secret`: the workspace's webhook signing secret `{ secret, madeAt }`, made on first look (013). `POST /api/connections/webhook-secret/rotate`: a new one in its place. The one secret that reaches the browser, for the workspace's members (decisions.md, 2026-12-12).
- Planned: `/api/runs` for run history and the step log.

**Calls out to:** the business's own systems, from Webhook steps (013): `POST` to the step's https:// address with a fixed JSON body (`WebhookRequest`: bot, run, step, contact, variables, `sentAt`) and the headers `Content-Type`, `User-Agent: Hatch-Webhooks/1`, `X-Hatch-Delivery` (a name-based UUID of run, step and deadline, for the business to dedupe on) and `X-Hatch-Signature-256` (`sha256=` and the hex HMAC-SHA256 of the body, keyed with the workspace's secret, `whsec_` included). Planned: customers' databases.

## How a message is handled

`run/MessageReceivedListener` → `IncomingMessages.handle`, in one transaction inside `WorkspaceScope`:

1. Skip anything but `text`, `button` (a template's quick reply) and `interactive` (a tapped button or list choice, 011). A tap's title is its `text`, so it can match a keyword too.
2. Dedupe on `wamid`, insert-first (`ProcessedMessages`). A message that starts nothing is recorded too.
3. If the team has the chat (`PausedConversations.isPaused`, 012), stop: no run starts or resumes. If the contact's waiting run is asleep on a Delay, stop too: the run wakes on its own.
4. If the contact has a `WAITING` run on this number, the message is its answer: `FlowRunner.resume` carries on from the waiting step (`FlowRunner.answer`). An Ask question keeps the text and leaves by `next`. Buttons, List and a waiting Send template leave by the tapped choice's output, or by `other` for anything else, and keep the title or typed text if they have a variable (011). It runs on the run's own version (`LiveFlows.published`, a `PublishedFlow`), even if the text matches another bot's keyword. A run that waited longer than 24 hours (`IncomingMessages.REPLY_WINDOW`) ends `EXPIRED` first, and the message goes on to step 5 (010).
5. `TriggerMatcher` checks the text against the live flows' keywords (`flow/LiveFlows`). No match: nothing happens, and the inbox still shows the message.
6. `FlowRunner.start` saves and flushes a `flow_runs` row, so a second active run fails on the index before anything is sent, then walks the steps from the trigger.

## Running a flow

- `FlowRunner` follows lines from the trigger's `next` through a map of (step, output) → step. Each step type is a `case` of a `switch` on the sealed `FlowNode` and returns the output it leaves by; a new node type doesn't compile until it has a case. No `NodeExecutor` interface (009's plan).
- At most 50 steps per message (`FlowRunner.MAX_STEPS`), so a loop can't spin forever.
- A problem in the flow itself (a line into the trigger, a line to a missing step, the step cap) throws `FlowRunFailedException`: the run is stored `FAILED` with the reason. Any other exception rolls the whole message back, dedupe row included, and the listener's retry handles it again.
- The walk stops when a step makes the run wait (Ask question, Buttons, List, Send template with "Wait for a tap"). The run is saved `WAITING` and resumed by the contact's next message. A Delay makes it wait for time instead: `DelayStep` sets `wake_at`, and `DueRuns` (`@Scheduled`, every 15 s, `hatch.engine.wake-every`) wakes it (012).
- Turning a bot off cancels its waiting runs (`WaitingRuns.cancelAll`, called from `FlowVersionService.turnOff`); a new version leaves them on theirs (decisions.md, 2026-12-10).

| Node | What it does |
|---|---|
| Trigger | Entry point. Keywords, each "is exactly" or "contains". Built (009). |
| Send message | Free-form text, `{{contact.name}}` (falls back to "there") and `{{contact.phone}}`. Built (009). Only inside the 24-hour window, which holds anyway while the bot answers the customer's own message. |
| Send template | One of the workspace's templates, with each blank rendered like a message's text and squeezed to one line (Meta refuses line breaks in a value). A blank that comes out empty fails the run. The step keeps a copy of the template's text; whether it's still approved is the connector's check. With `waitForTap` the run waits, with one output per quick reply (named by its text) plus `other`. Works outside the 24-hour window. Built (011, `SendTemplateStep`). |
| Ask question | Sends its text like a Send message, then the run waits; the reply is kept under `variable`. Built (010, `AskQuestionStep`). |
| Buttons / List | An interactive message with up to 3 buttons, or a list of up to 10 choices behind a button. The run waits, then leaves by the tapped choice's output or `other`. Built (011, `ChoicesStep`). |
| Condition | Leaves by `yes` or `no`: a kept value is, isn't, contains, is empty, isn't empty, is more or less than a number. Text is compared like keywords; the number checks read the first number in the value, and no number goes to `no`. Built (010, `ConditionStep`). |
| Set variable | Keeps a value, rendered like a message's text (so `{{contact.name}}` and `{{vars.x}}` work). Sends nothing. Built (010, `SetVariableStep`). |
| Parse | Looks in a kept value for a number, an email or a yes/no, keeps what it finds and leaves by `found`, or by `notFound` keeping nothing. The rules are on `ParseNode` and in `ParseStep`. Built (010). |
| Webhook | Calls the business's https:// address and leaves by `worked` (a 2xx within 10 s) or `didntWork` (anything else). When it worked, it keeps the values its `saves` name from a JSON answer (`order.status`, `items.0.name`; objects and lists as their JSON). The run sleeps on the step meanwhile, so messages start nothing. Built (013, `WebhookStep`, `WebhookCalls`, `AnswerPaths`). |
| Delay | Waits 1 minute to 24 hours, then carries on along `next`. Messages meanwhile start nothing. After the wait, a text only reaches the customer within 24 hours of their last message. Built (012, `DelayStep`, `DueRuns`). |
| Hand over | Pauses bots for the contact on that number, publishes `conversation.handed_over` with its note rendered like a message's text, and ends the run. No outputs. Built (012, `HandOverStep`). |

An output with nothing attached ends the run, so there's no End node.

**Trigger rules:** keywords, exact or contains, trimmed and case-insensitive (built). Exact beats contains across all live flows; a tie goes to the flow published first. Planned: first message ever, any message, button reply; regex once its cost is capped.

**Variables:** `{{contact.name}}`, `{{contact.phone}}` (009), `{{vars.x}}` (010; empty when the run kept nothing, `$` and `\` kept as typed). A run's values are text, at most 1000 characters each (`FlowRun.MAX_VALUE_LENGTH`, cut there) and belong to the run, not the contact (decisions.md, 2026-12-10).

## Key rules

- **Live versions:** at most one live version per flow. Publishing version n makes the older ones not live; a late, older `flow.published` is stored but never made live; `flow.unpublished` for version n sets every version up to n not live (`FlowVersionService`).
- **A live bot answers on every number in the workspace.** Choosing numbers per bot comes later.
- **Keywords are normalised exactly like platform-service's `FlowChecker.normalized`** (`strip().toLowerCase(Locale.ROOT)`), so a keyword refused there as a duplicate would also clash here. Change both together.
- **Message IDs are derived:** a Send message's `messageId` is a name-based UUID of `wamid`, step ID and step number, so a retry after a rollback sends the same IDs and the connector's send dedupe stops a second send.
- **A tap matches by ID:** Buttons and List send each choice as `<step id>:<choice id>`, so a tap on another step's message never picks a choice here and goes by `other`. A template's quick reply has no ID of its own; its text, which Meta sends back as the payload, names its output (decisions.md, 2026-12-11).
- **The team's chats:** the engine keeps its own pause per number and contact, set by Hand over in the run's transaction and by the inbox's events. Only a newer change counts, since a hand back can overtake its takeover (decisions.md, 2026-12-11). A takeover that counted cancels the contact's waiting run, sleeping ones included; after a hand back the bot starts fresh.
- **Waking a run:** `DueRuns` finds the workspaces with due runs by the native `findWorkspaceIdsWithDueRunsAcrossWorkspaces`, then wakes each run in its own transaction inside its workspace's scope, locked and checked again. A run that fails to wake is logged as an error and retried next round. The woken run gets a `MessageReceived` built from the run (`FlowRun.wakeMessage`, ID `wake:<run>:<step>:<wake time>`), so message IDs stay stable on a retry (decisions.md, 2026-12-12).
- **One active run per contact and number,** across all bots (010): the partial unique index is the backstop, and the listener's single consumer handles one message at a time.
- **Webhook calls** (013, decisions.md 2026-12-12): made once, never retried, after the message's transaction commits (`@TransactionalEventListener`), on `WebhookCalls`' own 4 threads (queue of 100), never on the listener's. The run sleeps with a 15 s deadline as its `wake_at`; the answer wakes it in its own locked transaction if it still sleeps on that step at that deadline, and `DueRuns` wakes it by `didntWork` if the answer never comes (an engine restart mid-call included).
- **Webhook addresses:** checked on every call by `WebhookAddresses`: https only, and every IP the host resolves to must be public (no loopback, private, link-local incl. cloud metadata, CGNAT, multicast, unspecified, IPv6 ULA). No redirects, 3 s to connect, 10 s for the whole answer, at most 64 KB of it (more counts as `didntWork`). Publishing only checks the address's shape. `hatch.engine.webhooks.allow-localhost-for-tests` lets `http://localhost` through, for the tests only.
- **Failing events:** tried 3 times, 1 second apart, then dead-lettered, as in the inbox.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

- `flow.published` and `flow.unpublished` come on separate queues, so an unpublish can overtake its publish. It throws when the version isn't there, and the retry a second later finds it.
- `LiveFlows` parses every live definition on every incoming message. Fine at this size; it's the first place to cache if it shows up.
- Two messages from the same contact can arrive almost together. The second can become the answer to the question the first one asked ("hi", "hi" → name = "hi"); accepted in 010, and pinned by a test in `BotAnswersTests`.
- A field added to a step's record needs a default in the record's constructor (object type, `null` → `false` or empty). Stored versions are JSON and never migrated, and Jackson 3 refuses a missing primitive (011, Bugs fixed).
- A tap on an older template with the same quick-reply text also matches a waiting Send template, since the payload carries no step ID. Accepted (011).
- `FlowRun.keep` replaces the variables map instead of changing it in place, so Hibernate sees the JSONB change.
- `MessageText` fills in every placeholder in one pass. Text that came from a customer (their WhatsApp name, an answer, a webhook's value) must never be read again as a placeholder, or a name like `{{vars.code}}` reveals what the run kept. A new placeholder goes into `PLACEHOLDER` and `valueOf`, never into a second replace (010, Bugs fixed, 2026-12-13).
- An expired run is flushed before the new run is inserted, or the insert hits the one-active-run index.
- `DueRuns` runs during the integration tests too. Tests of a Delay set `wake_at` into the past and call `wakeDueRuns` themselves; if the scheduler gets there first, the lock and re-check make the second call do nothing.
- A delay can end up to one round (15 s) late. Fine for reminders; don't promise to-the-second timing.
- `HttpRequest.timeout` only covers the answer's headers. `WebhookCalls` waits on `sendAsync` with `get(10 s)` instead, so a system that trickles its body out can't hold a call thread (013).
- DNS rebinding: `HttpClient` looks the host up again after `WebhookAddresses` checked it. Closing that needs a client that connects to the checked IP (013, Follow-ups).
- Without `ENGINE_ENCRYPTION_KEY` (empty in local Compose), a Webhook step fails its message and Settings can't show the secret. Staging's deploy generates it; losing it makes stored secrets unreadable, so back up `~/hatch/.env`.

## Open questions

- Opt-out keywords like "STOP": global rule in the engine, or a normal trigger?

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `engine` database, RabbitMQ and health. No tables yet.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): resource server: every request needs a valid Keycloak token (health stays public).
- [009-first-bot](../features/009-first-bot/technical.md): `tenancy/`, `flow_versions` and the publish listeners (slice 2); `message.received`, `TriggerMatcher`, `FlowRunner`, `SendMessageStep`, `flow_runs` and `processed_messages` (slice 3).
- [010-variables-and-logic](../features/010-variables-and-logic/technical.md): node and edge renames (slice 1); `V3`, waiting runs, resume, expiry, cancel on turn off, `{{vars.*}}`, `AskQuestionStep` and `OutgoingMessages` (slice 2); `ConditionStep` (slice 3); `SetVariableStep` (slice 4); `ParseStep` (slice 5).
- [011-send-template-and-choices](../features/011-send-template-and-choices/technical.md): `SendTemplateStep` and `OutgoingMessages.sendTemplate` (slice 1); `ChoicesStep`, resume by choice and `interactive` / `button` messages read (slices 2, 3); a waiting Send template (slice 4).
- [012-hand-over-and-delay](../features/012-hand-over-and-delay/technical.md): `V4`, `pause/` and `HandOverStep` (slice 1); `TeamChats`, the takeover and hand back listeners, `WaitingRuns.cancelFor` (slice 2); `V5`, `DelayStep`, `DueRuns`, `FlowRunner.wake` and `@EnableScheduling` (slice 3).
- [013-webhook-step](../features/013-webhook-step/technical.md): `WebhookStep`, `WebhookCalls`, `WebhookAddresses`, `FlowRunner.webhookAnswered` and waking by `didntWork` (slice 1); `AnswerPaths` and the answer read whole within 10 s and 64 KB (slice 2); `V6`, `secret/` and `X-Hatch-Signature-256` (slice 3).
- [014-dashboard-and-activity-feed](../features/014-dashboard-and-activity-feed/technical.md): `flow.run.completed` from `FlowRunner` when a run finishes (slice 3).

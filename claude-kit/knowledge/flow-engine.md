# flow-engine

> **Status:** on staging: keeps each published flow version and answers keyword triggers with Send message steps (009) · **Base package:** `com.hatch.engine` · **Port:** 8083 · **Database:** `engine`
> Loaded automatically when working in `services/flow-engine/`. Keep it short and true. Run `/sync-knowledge flow-engine` if it drifts from the code.

## What it does

Runs the chatbots. When a message comes in, it decides whether a flow should start or continue. It then runs the flow step by step and keeps track of where each contact is. It also runs the webhook and database steps against the customer's own systems (planned).

## What it owns

- The `engine` database and its Postgres user. No other service's user can connect to it.
- `flow_versions` (workspace-scoped, `flow/`): its own copy of every published version, from `flow.published`: flow ID, version, name, definition (JSONB), `published_at` and `live`. `UNIQUE (workspace_id, flow_id, version)`.
- `flow_runs` (workspace-scoped, `run/`): one per started run, with its exact version (foreign key), number, contact, the `wamid` that started it, status (`RUNNING`, `COMPLETED`, `FAILED`) and failure reason. Planned: `WAITING`, variables, `resume_at` (010).
- `processed_messages` (`run/`): every `wamid` already handled, for dedupe. Not workspace-scoped, as in the connector.
- Planned: `run_steps` (a log of every step a run executed), `database_connections` (customers' connection details, encrypted credentials).

## Talks to

**Listens to** (each with its own queue and `.dlq`):

- `flow.published` (`flow-engine.flow.published`): stores the version.
- `flow.unpublished` (`flow-engine.flow.unpublished`): sets the flow's versions not live.
- `message.received` (`flow-engine.message.received`): matches and runs a flow.
- Planned: `conversation.takeover`, `conversation.released`.

**Publishes:** `message.send` with `sender: BOT`, one per Send message step, inside the message's transaction. Planned: `flow.run.started`, `flow.run.completed`, `flow.run.failed`, `conversation.handover.requested`.

**REST endpoints (planned):**

- `/api/connections`: manage customer database connections, and test a connection
- `/api/runs`: run history and the step log, for debugging a flow

**Calls out to:** nothing yet. Planned: customers' webhook URLs and customers' databases.

## How a message is handled

`run/MessageReceivedListener` → `IncomingMessages.handle`, in one transaction inside `WorkspaceScope`:

1. Skip anything but text.
2. Dedupe on `wamid`, insert-first (`ProcessedMessages`). A message that starts nothing is recorded too.
3. `TriggerMatcher` checks the text against the live flows' keywords (`flow/LiveFlows`). No match: nothing happens, and the inbox still shows the message.
4. `FlowRunner` starts a `flow_runs` row and walks the steps from the trigger.

Planned: if a human has taken over, do nothing (011); if the contact has a run waiting for a reply, feed the message to it (010).

## Running a flow

- `FlowRunner` follows lines from the trigger's `next` through a map of (step, output) → step. Each step type is a `case` of a `switch` on the sealed `FlowNode` and returns the output it leaves by; a new node type doesn't compile until it has a case. No `NodeExecutor` interface (009's plan).
- At most 50 steps per message (`FlowRunner.MAX_STEPS`), so a loop can't spin forever.
- A problem in the flow itself (a line into the trigger, a line to a missing step, the step cap) throws `FlowRunFailedException`: the run is stored `FAILED` with the reason. Any other exception rolls the whole message back, dedupe row included, and the listener's retry handles it again.
- Planned: run until a step has to wait (ask question, delay), save the run's state after every step, and a scheduled job resumes runs that are due.

| Node | What it does |
|---|---|
| Trigger | Entry point. Keywords, each "is exactly" or "contains". Built (009). |
| Send message | Free-form text, `{{contact.name}}` (falls back to "there") and `{{contact.phone}}`. Built (009). Only inside the 24-hour window, which holds anyway while the bot answers the customer's own message. |
| Send template | Approved template with variables. Works any time. (011) |
| Ask question | Sends a question, waits for the reply, saves it to a variable. (010) |
| Buttons / list | Interactive message that branches on the choice. (011) |
| Condition | Branches on variables. (010) |
| Set variable | Sets or changes a variable. (010) |
| Webhook | Calls the customer's URL and can save the response to variables. (milestone 5) |
| Database | Runs a query on the customer's database and can save results to variables. (milestone 5) |
| Delay | Waits a set time. (011) |
| Hand over to human | Pauses the bot and flags the conversation in the inbox. (011) |

An output with nothing attached ends the run, so there's no End node.

**Trigger rules:** keywords, exact or contains, trimmed and case-insensitive (built). Exact beats contains across all live flows; a tie goes to the flow published first. Planned: first message ever, any message, button reply; regex once its cost is capped.

**Variables:** `{{contact.name}}`, `{{contact.phone}}` (built). Planned: `{{vars.orderId}}`.

## Key rules

- **Live versions:** at most one live version per flow. Publishing version n makes the older ones not live; a late, older `flow.published` is stored but never made live; `flow.unpublished` for version n sets every version up to n not live (`FlowVersionService`).
- **A live bot answers on every number in the workspace.** Choosing numbers per bot comes later.
- **Keywords are normalised exactly like platform-service's `FlowChecker.normalized`** (`strip().toLowerCase(Locale.ROOT)`), so a keyword refused there as a duplicate would also clash here. Change both together.
- **Message IDs are derived:** a Send message's `messageId` is a name-based UUID of `wamid`, step ID and step number, so a retry after a rollback sends the same IDs and the connector's send dedupe stops a second send.
- **Planned:** one active run per contact per WhatsApp number (010).
- **Database step (planned):** parameterised queries only, never string concatenation. Timeouts and row limits on every query. Small, capped connection pools per customer database. Start with PostgreSQL and MySQL.
- **Webhook step (planned):** block calls to internal and private IP ranges (no SSRF). Set timeouts, cap the response size, retry with backoff.
- Customer database credentials are encrypted at rest and never returned by the API.
- **Failing events:** tried 3 times, 1 second apart, then dead-lettered, as in the inbox.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

- `flow.published` and `flow.unpublished` come on separate queues, so an unpublish can overtake its publish. It throws when the version isn't there, and the retry a second later finds it.
- `LiveFlows` parses every live definition on every incoming message. Fine at this size; it's the first place to cache if it shows up.
- Two messages from the same contact can arrive almost together. Once runs wait for replies (010), handle one contact's messages in order (for example, lock the run row while processing).

## Open questions

- When a flow is unpublished, do waiting runs finish on their version? Moot in 009 (runs end within one message); decide in 010.
- Opt-out keywords like "STOP": global rule in the engine, or a normal trigger?

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `engine` database, RabbitMQ and health. No tables yet.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): resource server: every request needs a valid Keycloak token (health stays public).
- [009-first-bot](../features/009-first-bot/technical.md): `tenancy/`, `flow_versions` and the publish listeners (slice 2); `message.received`, `TriggerMatcher`, `FlowRunner`, `SendMessageStep`, `flow_runs` and `processed_messages` (slice 3).

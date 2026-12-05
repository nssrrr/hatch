# flow-engine

> **Status:** running on staging with its database, RabbitMQ and Keycloak token checks · **Base package:** `com.hatch.engine` · **Port:** 8083 · **Database:** `engine`
> Loaded automatically when working in `services/flow-engine/`. Keep it short and true. Run `/sync-knowledge flow-engine` if it drifts from the code.

## What it does

Runs the chatbots. When a message comes in, it decides whether a flow should start or continue. It then runs the flow step by step and keeps track of where each contact is. It also runs the webhook and database steps against the customer's own systems.

## What it owns

- The `engine` database and its Postgres user. No other service's user can connect to it.
- `flow_definitions`: its own copy of every published flow version, from `flow.published`
- `flow_runs`: where each contact is in a flow, its variables, and when it should resume
- `run_steps`: a log of every node a run executed, used for debugging and stats
- `database_connections`: customers' database connection details, with encrypted credentials
- `processed_events`: event IDs we've already handled, for dedupe

## Talks to

**Listens to:** `message.received`, `flow.published`, `flow.unpublished`, `conversation.takeover`, `conversation.released`.

**Publishes:** `message.send`, `flow.run.started`, `flow.run.completed`, `flow.run.failed`, `conversation.handover.requested`.

**REST endpoints (planned):**

- `/api/connections`: manage customer database connections, and test a connection
- `/api/runs`: run history and the step log, for debugging a flow

**Calls out to:** customers' webhook URLs and customers' databases.

## How a message is handled

1. Skip it if we've already seen the event.
2. If a human has taken over the conversation, do nothing.
3. If the contact has a run waiting for a reply, feed the message to that run.
4. Otherwise, check the trigger rules for that WhatsApp number. The highest priority match starts a new run.
5. If nothing matches, do nothing. The inbox still shows the message.

## Running a flow

- Execute nodes one after another until a node has to wait (ask question, delay) or the flow ends.
- Save the run's state after every node, so a restart picks up where it left off.
- A waiting run stores `resume_at`. A scheduled job picks up runs that are due.
- Each node type has its own small executor class. This is one of the few places where an interface (`NodeExecutor`) earns its place, because there are many real implementations.

| Node | What it does |
|---|---|
| Trigger | Entry point. Holds the trigger rules. |
| Send message | Free-form text. Only inside the 24-hour window. |
| Send template | Approved template with variables. Works any time. |
| Ask question | Sends a question, waits for the reply, saves it to a variable. |
| Buttons / list | Interactive message that branches on the choice. |
| Condition | Branches on variables. |
| Set variable | Sets or changes a variable. |
| Webhook | Calls the customer's URL and can save the response to variables. |
| Database | Runs a query on the customer's database and can save results to variables. |
| Delay | Waits a set time. |
| Hand over to human | Pauses the bot and flags the conversation in the inbox. |
| End | Ends the run. |

**Trigger rules:** keyword (exact, contains, regex), first message ever, any message, button reply. Each rule has a priority and the highest match wins.

**Variables:** `{{contact.name}}`, `{{contact.phone}}`, `{{vars.orderId}}`.

## Key rules

- One active run per contact per WhatsApp number.
- Cap how many nodes a run can execute in one go, so a loop in a flow can't spin forever.
- **Database step:** parameterised queries only, never string concatenation. Timeouts and row limits on every query. Small, capped connection pools per customer database. Start with PostgreSQL and MySQL.
- **Webhook step:** block calls to internal and private IP ranges (no SSRF). Set timeouts, cap the response size, retry with backoff.
- Customer database credentials are encrypted at rest and never returned by the API.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

- Two messages from the same contact can arrive almost together. Handle one contact's messages in order (for example, lock the run row while processing).

## Open questions

- When a flow is unpublished, active runs probably finish on their version. Confirm when we build publishing.
- Opt-out keywords like "STOP": global rule in the engine, or a normal trigger?

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `engine` database, RabbitMQ and health. No tables yet.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): resource server: every request needs a valid Keycloak token (health stays public).

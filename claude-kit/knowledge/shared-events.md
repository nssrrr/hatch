# shared-events

> **Status:** not started · **Package:** `com.hatch.events`
> Loaded automatically when working in `services/shared-events/`. Keep it short and true. Run `/sync-knowledge shared-events` if it drifts from the code.

## What it is

Not a service. A tiny Java module holding only the event records that services send each other. No logic, no Spring, no helpers. If something isn't an event payload, it doesn't belong here.

## Conventions

- **RabbitMQ:** one durable topic exchange, `hatch.events`. Each service declares it at startup in its `messaging/MessagingConfig`. The routing key is the event name.
- **Queues:** each consumer has its own queue named `<service>.<event>`, e.g. `flow-engine.message.received`. Every queue has a dead-letter queue for messages that keep failing.
- **Names:** facts are in the past tense (`message.received`). Commands are verbs (`message.send`).
- **Every event carries** `eventId` (for dedupe), `workspaceId` and `occurredAt`.
- **Changing an event:** adding a field is fine. Never rename or remove one. A breaking change means a new event name.
- One Java record per file.

## Event catalogue (planned)

| Event | From | To | Meaning |
|---|---|---|---|
| `message.received` | whatsapp-connector | flow-engine, inbox-service, platform-service | A customer sent a message. |
| `message.send` | flow-engine, inbox-service | whatsapp-connector | Please send this message. |
| `message.sent` | whatsapp-connector | inbox-service, platform-service | Meta accepted the message. Includes the `wamid` and who sent it. |
| `message.status` | whatsapp-connector | inbox-service | Delivered, read, or failed with a reason. |
| `account.connected` | whatsapp-connector | platform-service | A WhatsApp number was connected. |
| `flow.published` | platform-service | flow-engine | A new published version, with the full definition. |
| `flow.unpublished` | platform-service | flow-engine | Stop starting new runs of this flow. |
| `flow.run.started` / `completed` / `failed` | flow-engine | platform-service | For stats, XP and the activity feed. |
| `conversation.handover.requested` | flow-engine | inbox-service | The bot wants a human to step in. |
| `conversation.takeover` | inbox-service | flow-engine | A human took over, so the bot pauses. |
| `conversation.released` | inbox-service | flow-engine | The bot can run again. |

## Gotchas

None yet.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the module exists and every service depends on it. No events yet; the `hatch.events` exchange is declared by each service.

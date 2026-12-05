# shared-events

> **Status:** `account.connected` and `message.received` in use · **Package:** `com.hatch.events`
> Loaded automatically when working in `services/shared-events/`. Keep it short and true. Run `/sync-knowledge shared-events` if it drifts from the code.

## What it is

Not a service. A tiny Java module holding only the event records that services send each other. No logic, no Spring, no helpers. If something isn't an event payload, it doesn't belong here.

## Conventions

- **RabbitMQ:** one durable topic exchange, `hatch.events`. Each service declares it at startup in its `messaging/MessagingConfig`. The routing key is the event name.
- **Queues:** each consumer has its own queue named `<service>.<event>`, e.g. `flow-engine.message.received`. Every queue has a dead-letter queue for messages that keep failing.
- **Names:** facts are in the past tense (`message.received`). Commands are verbs (`message.send`).
- **Every event carries** `eventId` (for dedupe), `workspaceId` and `occurredAt`.
- **Changing an event:** adding a field is fine. Never rename or remove one. A breaking change means a new event name.
- One Java record per file. Each record has a `ROUTING_KEY` constant holding its event name.
- **Format:** JSON (Jackson), sent with each service's `JacksonJsonMessageConverter` bean, so no service depends on Java serialisation.

## Event catalogue

Built so far (the rest are planned):

- `account.connected` (004 slice 2): `AccountConnected(eventId, workspaceId, occurredAt, phoneNumberId, displayNumber, verifiedName)`. Published on every connect, including a reconnect with a new token. Nobody listens yet.
- `message.received` (004 slice 3): `MessageReceived(eventId, workspaceId, occurredAt, wamid, phoneNumberId, contactWaId, contactName, type, text, sentAt)`. `wamid` is the dedupe key, not `eventId`: a Meta retry after a failed commit is a new event with the same `wamid`. `sentAt` is Meta's timestamp. `text` is null for anything but text. inbox-service listens (`inbox-service.message.received`).

| Event | From | To | Meaning |
|---|---|---|---|
| `message.received` | whatsapp-connector | flow-engine, inbox-service, platform-service | A customer sent a message. |
| `message.send` | flow-engine, inbox-service | whatsapp-connector | Please send this message. |
| `message.sent` | whatsapp-connector | inbox-service, platform-service | Meta accepted the message. Includes the `wamid` and who sent it. |
| `message.status` | whatsapp-connector | inbox-service | Delivered, read, or failed with a reason. |
| `account.connected` | whatsapp-connector | platform-service (later, for badges and onboarding) | A WhatsApp number was connected, or connected again. |
| `flow.published` | platform-service | flow-engine | A new published version, with the full definition. |
| `flow.unpublished` | platform-service | flow-engine | Stop starting new runs of this flow. |
| `flow.run.started` / `completed` / `failed` | flow-engine | platform-service | For stats, XP and the activity feed. |
| `conversation.handover.requested` | flow-engine | inbox-service | The bot wants a human to step in. |
| `conversation.takeover` | inbox-service | flow-engine | A human took over, so the bot pauses. |
| `conversation.released` | inbox-service | flow-engine | The bot can run again. |

## Gotchas

- **Listeners have no workspace.** There's no `X-Workspace-Id` on an event, so a listener runs its work in `WorkspaceScope.run(event.workspaceId(), ...)` and opens the transaction inside it (see inbox-service).
- **Dead letters:** declare the queue with `deadLetterExchange("")` and `deadLetterRoutingKey("<queue>.dlq")`, and turn on listener retry with `default-requeue-rejected: false`. Without that, Spring requeues a failing event forever. Boot 4.2's retry property is `retry.max-retries` (retries after the first try).
- **In tests,** `rabbitTemplate.receive(queue, timeout)` subscribes and then unsubscribes, so an auto-delete queue (like `AmqpAdmin.declareQueue()`'s) is gone after the first receive. Declare an exclusive queue that isn't auto-delete.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the module exists and every service depends on it. No events yet; the `hatch.events` exchange is declared by each service.
- [004-connect-and-receive](../features/004-connect-and-receive/technical.md): `AccountConnected` (slice 2), `MessageReceived` (slice 3).

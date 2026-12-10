# shared-events

> **Status:** `account.connected`, `message.received` (004), `message.send`, `message.sent` and `message.status` (005), `flow.published` and `flow.unpublished` (009) in use · **Package:** `com.hatch.events`
> Loaded automatically when working in `services/shared-events/`. Keep it short and true. Run `/sync-knowledge shared-events` if it drifts from the code.

## What it is

Not a service. A tiny Java module holding only the event records that services send each other. No logic, no Spring, no helpers. If something isn't an event payload, it doesn't belong here.

`com.hatch.events.flow` holds the flow definition, part of `flow.published`'s payload (009): `FlowDefinition(nodes, edges)`, the sealed `FlowNode` (`TriggerNode`, `SendMessageNode`), `Keyword`, `FlowEdge`, `Position`. Jackson maps a node by its `type` property (`trigger`, `sendMessage`), which is why the module depends on `jackson-annotations` (decisions.md, 2026-12-10). A new kind of step is a new record plus a line in `@JsonSubTypes`.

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
- `message.send` (005 slice 1; `sender` since 009): `MessageSend(eventId, workspaceId, occurredAt, messageId, phoneNumberId, to, type, text, sender)`. `messageId` is the sender's ID for the message and the dedupe key: the connector sends each `messageId` at most once. `to` is the customer's WhatsApp ID. `type` is `text` for now. `sender` is the nested enum `AGENT` or `BOT` (decisions.md, 2026-12-10). inbox-service publishes agents' replies, flow-engine the bot's messages. whatsapp-connector listens (`whatsapp-connector.message.send`) and ignores `sender`; inbox-service listens (`inbox-service.message.send`) and stores the `BOT` ones.
- `message.sent` (005 slice 1): `MessageSent(eventId, workspaceId, occurredAt, messageId, wamid)`. Meta accepted the message; `wamid` is what its status updates refer to. inbox-service listens (`inbox-service.message.sent`), for replies and bot messages alike.
- `flow.published` (009 slice 2): `FlowPublished(eventId, workspaceId, occurredAt, flowId, version, name, definition)`, with the whole `FlowDefinition`, so the engine never calls back. Dedupe: the engine's unique `(workspace_id, flow_id, version)`. platform-service publishes just before its commit; flow-engine listens (`flow-engine.flow.published`).
- `flow.unpublished` (009 slice 2): `FlowUnpublished(eventId, workspaceId, occurredAt, flowId, version)`, the version that was live. Idempotent by nature. flow-engine listens (`flow-engine.flow.unpublished`).
- `message.status` (005 slice 2): `MessageStatus(eventId, workspaceId, occurredAt, messageId, wamid, status, reason, at)`. `status` is the nested enum `SENT`, `DELIVERED`, `READ` or `FAILED`. `wamid` is null when the message never reached Meta. `reason` is set only for `FAILED`, written for the agent. `at` is Meta's timestamp for webhook statuses. No dedupe: consumers only ever move a status forward, so duplicates and out-of-order statuses are harmless. whatsapp-connector publishes; inbox-service listens (`inbox-service.message.status`).

| Event | From | To | Meaning |
|---|---|---|---|
| `message.received` | whatsapp-connector | flow-engine, inbox-service, platform-service | A customer sent a message. |
| `message.send` | flow-engine, inbox-service | whatsapp-connector, inbox-service (bot messages) | Please send this message. Says whether an agent or the bot wrote it. |
| `message.sent` | whatsapp-connector | inbox-service, platform-service | Meta accepted the message. Includes the `wamid`. |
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
- [005-live-chat-and-replies](../features/005-live-chat-and-replies/technical.md): `MessageSend` and `MessageSent` (slice 1), `MessageStatus` (slice 2).
- [009-first-bot](../features/009-first-bot/technical.md): `com.hatch.events.flow` (slice 1), `FlowPublished` and `FlowUnpublished` (slice 2), `MessageSend.sender` (slice 4).

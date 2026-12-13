# shared-events

> **Status:** `account.connected`, `message.received` (004), `message.send`, `message.sent` and `message.status` (005), `flow.published` and `flow.unpublished` (009) in use; `message.send` carries templates (008) and buttons or lists (011), `message.received` a tapped choice (011); `conversation.handed_over`, `conversation.taken_over` and `conversation.handed_back` (012) in use; flow definitions carry Webhook steps with their saves (013); `flow.run.completed`, and platform-service listening to `account.connected` and `message.received` (014), and to `message.send` (015) · **Package:** `com.hatch.events`
> Loaded automatically when working in `services/shared-events/`. Keep it short and true. Run `/sync-knowledge shared-events` if it drifts from the code.

## What it is

Not a service. A tiny Java module holding only the event records that services send each other. No logic, no Spring, no helpers. If something isn't an event payload, it doesn't belong here.

`com.hatch.events.flow` holds the flow definition, part of `flow.published`'s payload (009): `FlowDefinition(nodes, edges)`, the sealed `FlowNode` (`TriggerNode`, `SendMessageNode`; since 010 `AskQuestionNode`, `ConditionNode` with its `Operator` enum, `SetVariableNode`, `ParseNode` with its `Kind` enum; since 011 `SendTemplateNode` (which can wait for a tap on its `quickReplies`, one output per reply text plus `other`), and `ButtonsNode` and `ListNode` with their `Choice(id, title, description)`s and the shared `Choice.OTHER` port; since 012 `HandOverNode(id, position, note)`, which has no outputs, and `DelayNode(id, position, amount, unit)` with its `Unit` enum and `duration()`; since 013 `WebhookNode(id, position, url, saves)`, with the ports `WebhookNode.WORKED` (`worked`) and `DIDNT_WORK` (`didntWork`) and its `Save(path, variable)`s, the values it keeps from a JSON answer; `saves` is empty when missing, so versions published before it still read), `Keyword`, `FlowEdge`, `Position`. Jackson maps a node by its `type` property (`trigger`, `sendMessage`, `sendTemplate`, `askQuestion`, `buttons`, `list`, `condition`, `setVariable`, `parse`, `handOver`, `delay`, `webhook`), which is why the module depends on `jackson-annotations` (decisions.md, 2026-12-10). A new kind of step is a new record plus a line in `@JsonSubTypes`, and flow-engine's `FlowRunner` won't compile without a `case` for it. The engine must know a node type before platform-service can publish one; one deploy ships both.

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
- `message.received` (004 slice 3; `choiceId` since 011): `MessageReceived(eventId, workspaceId, occurredAt, wamid, phoneNumberId, contactWaId, contactName, type, text, sentAt, choiceId)`. `wamid` is the dedupe key, not `eventId`: a Meta retry after a failed commit is a new event with the same `wamid`. `sentAt` is Meta's timestamp. `text` is null for anything but text, a tapped button (type `interactive`, the button's title) or a tapped template quick reply (type `button`, its text; 008). `choiceId` is the tapped choice's ID as the bot sent it (`<step id>:<choice id>`), or a quick reply's payload; null for anything typed (011). inbox-service listens (`inbox-service.message.received`).
- `message.send` (005 slice 1; `sender` since 009, `template` since 008, `interactive` since 011): `MessageSend(eventId, workspaceId, occurredAt, messageId, phoneNumberId, to, type, text, sender, template, interactive)`. `messageId` is the sender's ID for the message and the dedupe key: the connector sends each `messageId` at most once. `to` is the customer's WhatsApp ID. `type` is `text`, or `template` when `template` is set: `MessageSend.Template(name, language, headerValues, bodyValues)`, the values for the header's and body's `{{n}}` in order; `text` is then the filled-in body, for the inbox to show, and the connector builds what WhatsApp gets from its own copy of the template (008). `type` `interactive` has `interactive`: `MessageSend.Interactive(kind, buttonLabel, choices)`, `kind` `buttons` or `list`, each `Choice(id, title, description)`; `text` is the message above the choices, and the window applies as for text (011). `sender` is the nested enum `AGENT` or `BOT` (decisions.md, 2026-12-10). inbox-service publishes agents' replies, flow-engine the bot's messages. whatsapp-connector listens (`whatsapp-connector.message.send`) and ignores `sender`; inbox-service listens (`inbox-service.message.send`) and stores the `BOT` ones. platform-service listens (`platform-service.message.send`, 015) for badges, and keeps only the `AGENT` ones.
- `message.sent` (005 slice 1): `MessageSent(eventId, workspaceId, occurredAt, messageId, wamid)`. Meta accepted the message; `wamid` is what its status updates refer to. inbox-service listens (`inbox-service.message.sent`), for replies and bot messages alike.
- `flow.published` (009 slice 2): `FlowPublished(eventId, workspaceId, occurredAt, flowId, version, name, definition)`, with the whole `FlowDefinition`, so the engine never calls back. Dedupe: the engine's unique `(workspace_id, flow_id, version)`. platform-service publishes just before its commit; flow-engine listens (`flow-engine.flow.published`).
- `flow.unpublished` (009 slice 2): `FlowUnpublished(eventId, workspaceId, occurredAt, flowId, version)`, the version that was live. Idempotent by nature. flow-engine listens (`flow-engine.flow.unpublished`).
- `conversation.handed_over` (012 slice 1): `ConversationHandedOver(eventId, workspaceId, occurredAt, phoneNumberId, contactWaId, flowId, flowName, note)`. A bot's Hand over step handed the chat to the team. The engine has already paused bots for that contact and number in its own `paused_conversations`, in the same transaction, before publishing. `note` is the step's note filled in like a message's text, or empty. No conversation ID: the inbox finds the chat by number and contact. A retry can publish it twice; the inbox keeps the newest by `occurredAt`. flow-engine publishes; inbox-service listens (`inbox-service.conversation.handed_over`).
- `conversation.taken_over` (012 slice 2): `ConversationTakenOver(eventId, workspaceId, occurredAt, phoneNumberId, contactWaId, takenOverBy)`. An agent took the chat, with the button or by replying or sending a template while bots had it. `takenOverBy` is the agent's name. The engine pauses bots for that contact and number and cancels a run waiting there, unless it already has a newer change. inbox-service publishes, inside the request's transaction; flow-engine listens (`flow-engine.conversation.taken_over`).
- `conversation.handed_back` (012 slice 2): `ConversationHandedBack(eventId, workspaceId, occurredAt, phoneNumberId, contactWaId, handedBackBy)`. An agent gave the chat back to the bots, and the customer's next message starts a bot as usual. Only a newer change counts, so a hand back that overtakes its takeover wins. inbox-service publishes; flow-engine listens (`flow-engine.conversation.handed_back`).
- `flow.run.completed` (014 slice 3): `FlowRunCompleted(eventId, workspaceId, occurredAt, flowId, version, runId)`. A run reached the end of its flow, including through Hand over; not sent for a run that failed, was cancelled or expired. Sent from `FlowRunner` in the run's transaction, so a run woken from a Delay sends it when it finishes. Dedupe: platform-service's `processed_events`. flow-engine publishes; platform-service listens (`platform-service.flow.run.completed`) to count chats per bot for the feed's milestones.
- `message.status` (005 slice 2): `MessageStatus(eventId, workspaceId, occurredAt, messageId, wamid, status, reason, at)`. `status` is the nested enum `SENT`, `DELIVERED`, `READ` or `FAILED`. `wamid` is null when the message never reached Meta. `reason` is set only for `FAILED`, written for the agent. `at` is Meta's timestamp for webhook statuses. No dedupe: consumers only ever move a status forward, so duplicates and out-of-order statuses are harmless. whatsapp-connector publishes; inbox-service listens (`inbox-service.message.status`).

| Event | From | To | Meaning |
|---|---|---|---|
| `message.received` | whatsapp-connector | flow-engine, inbox-service, platform-service | A customer sent a message. |
| `message.send` | flow-engine, inbox-service | whatsapp-connector, inbox-service (bot messages), platform-service (badges) | Please send this message. Says whether an agent or the bot wrote it. |
| `message.sent` | whatsapp-connector | inbox-service, platform-service | Meta accepted the message. Includes the `wamid`. |
| `message.status` | whatsapp-connector | inbox-service | Delivered, read, or failed with a reason. |
| `account.connected` | whatsapp-connector | platform-service (the activity feed, 014) | A WhatsApp number was connected, or connected again. |
| `flow.published` | platform-service | flow-engine | A new published version, with the full definition. |
| `flow.unpublished` | platform-service | flow-engine | Stop starting new runs of this flow. |
| `flow.run.completed` | flow-engine | platform-service | A bot finished a chat. Counts runs for the feed's milestones (014). |
| `flow.run.started` / `failed` | flow-engine | platform-service | Planned: for stats. |
| `conversation.handed_over` | flow-engine | inbox-service | A bot handed the chat to the team, and bots there are already quiet. |
| `conversation.taken_over` | inbox-service | flow-engine | An agent took the chat: bots pause, and a run waiting there is cancelled. |
| `conversation.handed_back` | inbox-service | flow-engine | An agent gave the chat back to the bots. |

## Gotchas

- **Listeners have no workspace.** There's no `X-Workspace-Id` on an event, so a listener runs its work in `WorkspaceScope.run(event.workspaceId(), ...)` and opens the transaction inside it (see inbox-service).
- **Dead letters:** declare the queue with `deadLetterExchange("")` and `deadLetterRoutingKey("<queue>.dlq")`, and turn on listener retry with `default-requeue-rejected: false`. Without that, Spring requeues a failing event forever. Boot 4.2's retry property is `retry.max-retries` (retries after the first try).
- **In tests,** `rabbitTemplate.receive(queue, timeout)` subscribes and then unsubscribes, so an auto-delete queue (like `AmqpAdmin.declareQueue()`'s) is gone after the first receive. Declare an exclusive queue that isn't auto-delete.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the module exists and every service depends on it. No events yet; the `hatch.events` exchange is declared by each service.
- [004-connect-and-receive](../features/004-connect-and-receive/technical.md): `AccountConnected` (slice 2), `MessageReceived` (slice 3).
- [014-dashboard-and-activity-feed](../features/014-dashboard-and-activity-feed/technical.md): `FlowRunCompleted` (slice 3); platform-service starts listening to `account.connected` and `message.received` (slice 2).
- [005-live-chat-and-replies](../features/005-live-chat-and-replies/technical.md): `MessageSend` and `MessageSent` (slice 1), `MessageStatus` (slice 2).
- [009-first-bot](../features/009-first-bot/technical.md): `com.hatch.events.flow` (slice 1), `FlowPublished` and `FlowUnpublished` (slice 2), `MessageSend.sender` (slice 4).
- [008-send-a-template](../features/008-send-a-template/technical.md): `MessageSend.template` (slice 1).
- [011-send-template-and-choices](../features/011-send-template-and-choices/technical.md): `SendTemplateNode` (slice 1); `ButtonsNode`, `MessageSend.interactive`, `MessageReceived.choiceId` (slice 2); `ListNode`, `Choice.description` (slice 3); `SendTemplateNode.waitForTap`, `quickReplies`, `variable` (slice 4).
- [012-hand-over-and-delay](../features/012-hand-over-and-delay/technical.md): `HandOverNode` and `ConversationHandedOver` (slice 1); `ConversationTakenOver` and `ConversationHandedBack` (slice 2); `DelayNode` (slice 3).
- [010-variables-and-logic](../features/010-variables-and-logic/technical.md): `AskQuestionNode` (slice 2), `ConditionNode` (slice 3), `SetVariableNode` (slice 4), `ParseNode` (slice 5). No new events.
- [013-webhook-step](../features/013-webhook-step/technical.md): `WebhookNode` (slice 1) and its `saves` (slice 2).

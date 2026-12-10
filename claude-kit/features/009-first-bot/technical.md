# 009 First bot: technical

> **Status:** in progress · **Services:** frontend, platform-service, flow-engine, inbox-service, shared-events · **Started:** 2026-12-10 · **Done:** –
> Business side: [product.md](product.md)

## Summary

The first end-to-end bot. The frontend gets the flow builder: a hand-rolled canvas (pointer events, nodes as positioned cards, SVG curves for edges, pan and zoom by CSS transform) with a palette, an inspector and autosave. platform-service stores each flow's draft and its published versions, checks a flow before publishing, and publishes `flow.published` with the whole definition. flow-engine keeps its own copy of each version, matches incoming messages against live flows' keyword triggers, runs the flow and sends its messages through `message.send`, so the reply takes the same road as an agent's. inbox-service shows the bot's messages in the chat. Two node types: **Trigger** (keywords) and **Send message** (text with `{{contact.name}}`). First of three flow features: 010 adds variables and logic, 011 WhatsApp actions.

## Plan

### Approach

**The flow definition** is one JSON document, the same shape in the builder, platform-service, the event and the engine:

```json
{
  "nodes": [
    { "id": "trigger", "type": "trigger", "position": { "x": 80, "y": 160 }, "keywords": [{ "text": "hi", "match": "EXACT" }] },
    { "id": "n7f3k2", "type": "sendMessage", "position": { "x": 420, "y": 160 }, "text": "Hi {{contact.name}}!" }
  ],
  "edges": [{ "id": "e9q1x4", "from": "trigger", "port": "next", "to": "n7f3k2" }]
}
```

- Node and edge IDs are made in the browser, so the builder never waits on the server to place something.
- Each node type has a fixed set of output ports (Trigger and Send message: `next`; 010's Condition: `yes` and `no`). Every node but the trigger has one input. An output with nothing attached ends the run there, so there's no End node.
- The Java side of the definition lives in shared-events (`com.hatch.events.flow`), because it *is* the payload of `flow.published` and both platform-service (checks it) and flow-engine (runs it) need exactly that shape. `FlowNode` is a sealed interface with a record per node type, mapped by Jackson on the `type` property. Adding a node type is a new record; the engine's `switch` over the sealed type then fails to compile until it has an executor.

**Drafts and versions (platform-service).** Editing saves the draft (`PUT`, debounced autosave from the builder). Publishing checks the draft, copies it into a new `flow_versions` row that never changes, marks it live and publishes `flow.published`, all in one transaction. Turning off publishes `flow.unpublished`. A new flow starts with its trigger already placed.

**Checks before publishing** (`FlowChecker`), each problem tied to a node so the builder can highlight it:

- Exactly one trigger, with at least one non-blank keyword, and a step after it.
- Edges join nodes that exist, from a port the node has, one edge per output, none into the trigger.
- Every node is reachable from the trigger ("This step never runs: connect it or delete it").
- Send message has text, at most 4096 characters (WhatsApp's limit).
- No loops for now. The rule from 010 on: a loop must pass through a step that waits for the customer. In 009 nothing waits, so any loop would send messages until the step cap.
- No keyword already used by another live flow in the workspace ("'hi' already starts Welcome Bot").

**Running (flow-engine)**, for each `message.received`, inside `WorkspaceScope` and one transaction:

1. Dedupe on `wamid` (`processed_messages`, insert-first, as in the connector).
2. Text messages only.
3. Match the text (trimmed, case-insensitive) against the live flows' keywords. Exact beats contains; a tie goes to the flow published first. No match: nothing happens, and the inbox still has the message.
4. Start a `flow_runs` row and walk the nodes from the trigger, at most 50 steps. Each node type has its own small step class (`SendMessageStep`), picked by a `switch` on the sealed node type.
5. Send message renders `{{contact.name}}` and `{{contact.phone}}` from the event (the name falls back to "there") and publishes `message.send` on the number the customer wrote to. The `messageId` is derived from the incoming `wamid`, the node ID and the step number, so redoing the same message gives the same IDs and the connector's send dedupe stops a second send.
6. The run ends `COMPLETED`, or `FAILED` with a reason. Runs that wait for a reply come with 010.

**Bot messages in the inbox.** inbox-service also listens to `message.send`. A message ID it already has is an agent's reply (or a redelivery) and is skipped. Any other is a bot message: stored in the customer's conversation as outgoing, sender `BOT`, status `SENDING`. From there `message.sent` and `message.status` move its ticks exactly as they do for replies, and a refusal (say, a closed window) shows as "Not sent: …" like any reply. If the customer's own message hasn't reached the inbox yet (the two queues race), the listener fails and its retry finds the conversation a second later.

**The builder (frontend)**, hand-rolled as agreed (no canvas library):

- `FlowCanvas`: a world layer under `translate(x, y) scale(k)`. Nodes are absolutely positioned cards; edges are cubic Béziers in an SVG layer in the same world. Pointer events with `setPointerCapture`: drag a card to move it, drag from an output dot to a card to connect, drag the background to pan, wheel to zoom around the cursor (0.4× to 2×). Delete or Backspace removes the selected node or edge. "Fit" re-centres.
- Node config is edited in a side inspector, not inside the cards, so inputs never fight with dragging.
- Pure graph functions (`flow-graph.ts`: add, move, connect, remove, ports per type) hold the logic and get the unit tests; the components stay thin.
- The draft lives in a signal. Every change saves after 800 ms of quiet; the top bar says "Saving…" / "Saved".

Rejected:

- **A canvas library** (`@foblex/flow`, `ngx-vflow`): decided with you; the canvas needs are modest and the feel matters most on this screen.
- **The definition as a JSON string in the event, with a model in each service:** two copies of every node type that drift apart.
- **A `NodeExecutor` interface** (as flow-engine.md planned): a `switch` on the sealed node type does the same job, and the compiler catches a missing case.
- **Bot messages via `message.sent`** (as inbox-service.md planned): a message refused before Meta never gets `message.sent`, so a failed bot message would be invisible. It would also change the connector and `MessageSent`, which the parallel 007 work is in.
- **An End node:** an unconnected output already ends the run; an extra node to drag on every path is clutter.
- **SpEL or any expression language:** user input evaluated as code. 010 uses structured operations instead.

### Changes per service

| Service | Change |
|---|---|
| shared-events | `com.hatch.events.flow`: `FlowDefinition`, `FlowNode` (sealed), `TriggerNode` (with `Keyword`, match `EXACT` or `CONTAINS`), `SendMessageNode`, `FlowEdge`, `Position`. Events `FlowPublished` and `FlowUnpublished`. **New dependency:** `jackson-annotations` (managed by Spring Boot's BOM) for `@JsonTypeInfo` / `@JsonSubTypes`. |
| platform-service | `V2__flows.sql`. `flow/`: `Flow`, `FlowVersion`, their repositories, `FlowService`, `FlowController`, DTOs, `FlowChecker`, `FlowProblemsException`. Queue-free: it only publishes. |
| flow-engine | `V1__flows_and_runs.sql`. `tenancy/` (`WorkspaceScope`, `WorkspaceTenantResolver`, as in the other services). `flow/`: `FlowVersion`, listeners for `flow.published` / `flow.unpublished`. `run/`: `MessageReceivedListener`, `IncomingMessages`, `TriggerMatcher`, `FlowRunner`, `SendMessageStep`, `MessageText` (renders `{{…}}`), `FlowRun`, `ProcessedMessage`. Queues with dead letters. |
| inbox-service | Queue `inbox-service.message.send`. `BotMessages` (store a bot message). A `sender` column on messages (`AGENT`, `BOT`, null for incoming). |
| frontend | `flows/`: `FlowsPage`, `FlowBuilderPage`, `FlowCanvas`, `FlowNodeCard`, `NodePalette`, `NodeInspector`, `PublishCelebration`, `FlowsService`, `flow.models.ts`, `flow-graph.ts`. Route `flows/:id`; `flows` replaces `ComingSoonPage`. Inbox: bot bubbles with the bird avatar. |
| gateway, whatsapp-connector | Nothing. `/api/flows/**` already goes to platform-service. |

### Data

**platform-service, `V2__flows.sql`** (both workspace-scoped with `@TenantId`, foreign key to `workspaces`):

- `flows`: `id`, `workspace_id`, `name`, `definition` JSONB (the draft), `live_version` (null when off), `created_at`, `updated_at`.
- `flow_versions`: `id`, `workspace_id`, `flow_id`, `version`, `definition` JSONB, `published_at`, `published_by` (Keycloak `sub`). `UNIQUE (flow_id, version)`. Never updated.

**flow-engine, `V1__flows_and_runs.sql`:**

- `flow_versions` (workspace-scoped): `workspace_id`, `flow_id`, `version`, `name`, `definition` JSONB, `published_at`, `live`. `UNIQUE (workspace_id, flow_id, version)`. Publishing v2 sets the older ones not live; a late v1 is stored but not made live; `flow.unpublished` for version n sets every version up to n not live.
- `flow_runs` (workspace-scoped): `id`, `workspace_id`, `flow_id`, `version`, `phone_number_id`, `contact_wa_id`, `started_by_wamid`, `status` (`RUNNING`, `COMPLETED`, `FAILED`; `WAITING` in 010), `failure_reason`, `started_at`, `ended_at`.
- `processed_messages`: `wamid` primary key, `processed_at`. Not workspace-scoped (as in the connector).

**inbox-service, `V<next>__message_sender.sql`:** `messages.sender` (`AGENT`, `BOT`), existing replies set to `AGENT`.

JSONB columns map as a `String` with `@JdbcTypeCode(SqlTypes.JSON)`, as 007 settled for templates; the service's own `JsonMapper` turns it into `FlowDefinition`.

### Events and APIs

**Events** (also in `shared-events.md`):

- `flow.published`: `FlowPublished(eventId, workspaceId, occurredAt, flowId, version, name, FlowDefinition definition)`. Dedupe: the engine's unique `(workspace_id, flow_id, version)`. flow-engine listens (`flow-engine.flow.published`).
- `flow.unpublished`: `FlowUnpublished(eventId, workspaceId, occurredAt, flowId, version)`, the version that was live. flow-engine listens (`flow-engine.flow.unpublished`). Idempotent by nature.
- flow-engine listens to `message.received` (`flow-engine.message.received`) and publishes `message.send` (type `text`).
- inbox-service listens to `message.send` (`inbox-service.message.send`).
- `flow.run.*` events wait until someone listens (milestone 6).

**REST (platform-service):**

- `GET /api/flows`: `id`, `name`, `live`, `liveVersion`, `updatedAt`, newest first.
- `POST /api/flows` with `{ "name" }`: 201 with the flow, its definition holding one trigger.
- `GET /api/flows/{id}`: `id`, `name`, `definition`, `liveVersion`, `updatedAt`. 404 for another workspace's flow.
- `PUT /api/flows/{id}` with `{ "name", "definition" }`: saves the draft. 400 if the definition isn't valid JSON of known node types; config isn't checked until publish.
- `POST /api/flows/{id}/publish`: 200 with `{ "version" }`. 400 with `problems: [{ "nodeId", "message" }]` (a `ProblemDetail` property).
- `POST /api/flows/{id}/unpublish`: 204. Nothing happens if it isn't live.

### Slices

Each slice runs end to end and can be shown to someone.

1. [x] **Draw a bot.** **Done 2026-12-10**: checked on staging in Brave. Two builder bugs found there and fixed (Bugs fixed), and both fixes checked on staging after a second deploy.
   - platform-service: `V2`, `/api/flows` list, create, get, save.
   - shared-events: the definition records.
   - Frontend: Flows page (cards, Live/Draft pill, "Hatch a new bot", egg empty state), the builder with palette (Trigger, Send message), canvas (move, connect, delete, pan, zoom, fit), inspector, autosave.
   - **Check on staging:** hatch "Welcome Bot", set keywords, drag in a Send message, connect, move things around, reload: all still there. A second workspace doesn't see it.
2. [x] **Publish and turn off.** **Done 2026-12-10**: checked on staging in Brave (see the slice 2 notes).
   - platform-service: `FlowChecker`, `flow_versions`, publish, unpublish, both events.
   - flow-engine: `V1`, stores versions, keeps `live` right.
   - Frontend: Publish (problems highlighted on their nodes, with the message in the inspector), Live badge, Turn off, the hatching celebration.
   - **Check on staging:** an unconnected step or an empty message refuses to publish and highlights the step. A good flow publishes; the engine's table has version 1, live. Turn off sets it not live. Publishing again makes version 2.
3. [x] **The bot answers.** **Done 2026-12-10**: checked on staging with the simulator (see the slice 3 notes). "Deliver again" doesn't exist, so the duplicate rests on the automated test (Problems faced).
   - flow-engine: `message.received` listener, dedupe, `TriggerMatcher`, `FlowRunner`, `SendMessageStep`, `{{contact.name}}`, `flow_runs`.
   - **Check on staging, with the simulator:** "hi" from the pretend phone gets "Hi Sam!" back within seconds; "HI " does too; "goodbye" gets nothing. "Deliver again" on the simulator's message sends no second answer. After Turn off, "hi" gets nothing.
4. [ ] **Bot messages in the inbox.**
   - inbox-service: `message.send` listener, `sender` column, `BotMessages`.
   - Frontend: the bot's bubbles with the bird avatar and "Bot", ticks as for replies.
   - **Check on staging:** the inbox chat shows the customer's "hi" and the bot's answer below it, with ticks moving to read once the pretend phone reads it.
   - **Needs you, one check against real Meta:** with staging pointed back at Meta, "hi" from your phone gets the bot's answer.

### Assumptions

- **Numbered 009,** leaving 008 for "send a template" as the board promises. 010 (variables and logic) and 011 (WhatsApp actions) follow; their docs start with their own `/feature-start`.
- **A live bot answers on every number in the workspace.** Choosing numbers per bot comes later.
- **Keywords only:** exact or contains, trimmed, case-insensitive. First message, any message, regex and button-reply triggers come with trigger rules later. Regex waits until we cap its cost (a bad pattern can hang a thread).
- **No human takeover yet** (011). Until then the bot answers whatever a human is doing in the same chat.
- **Last write wins** on the draft. Two tabs editing one flow overwrite each other; fine for one person per workspace.
- **Desktop first:** under 760 px the builder shows the flow but suggests a bigger screen for editing.
- **Runs in 009 finish within one message**, so "one active run per contact" only starts to matter in 010.
- **The parallel session** is working in the connector and simulator (007), uncommitted, in this same folder. This feature doesn't touch either, nor `MessageSend` / `MessageSent`. Tests run per module (`-pl`), and deploys are agreed first, since `deploy.mjs` ships the whole working tree, their half-done work included.

### Risks

- **The hand-rolled canvas:** zoom maths, pointer capture across nested elements, text selection while dragging, touchpads (pinch arrives as `ctrlKey` wheel events). Keep the pointer logic in one place and test the graph functions, not the gestures.
- **Jackson 3 polymorphism from shared-events:** the annotations stay in `com.fasterxml.jackson.annotation` in Jackson 3, but sealed types and records need checking on the first slice. Fallback: register the subtypes on each service's `JsonMapper`.
- **The two queues racing in the inbox:** a bot message before its customer's message is handled by the listener's retry (3 tries, 1 s apart). A longer delay dead-letters the bot message: visible in RabbitMQ, missing in the inbox.
- **Deploy collisions with the parallel session:** both work in one folder, and a deploy ships everything. Agree each deploy.
- **Out-of-order `flow.published`:** a late older version must never become live. Covered by the `live` rule and a test.

## Implementation notes

### Slice 1: draw a bot (done 2026-12-10)

**shared-events** (`com.hatch.events.flow`): `FlowDefinition`, `FlowNode` (sealed, `@JsonTypeInfo` on `type`, `@JsonSubTypes` naming `trigger` and `sendMessage`), `TriggerNode`, `Keyword` (with the nested `Match` enum), `SendMessageNode`, `FlowEdge`, `Position`. The module's first dependency, `jackson-annotations`, version from Boot. Jackson 3 reads and writes the sealed records with no extra setup: the round trip in `FlowApiTests` proves it, so the planned fallback wasn't needed.

**platform-service** (`flow/`):

- `V2__flows.sql` holds only `flows`. `flow_versions` comes with publishing in slice 2 (V3), so no table sits unused.
- `Flow` stores the draft as a `String` mapped as JSON (as 007 does for templates). `FlowService` turns it into `FlowDefinition` with the app's `JsonMapper`.
- A new flow gets one trigger at (80, 160) with ID `trigger`.
- Saving checks only the shape: a name of at most 100 characters, the lists of steps and lines present, nothing null in them. Spring's JSON reader already refuses an unknown step type with a 400.
- `ApiExceptionHandler` is platform-service's first: 404 "This bot doesn't exist in this workspace." and 400 with the message written for the user.

**frontend** (`flows/`):

| File | What it does |
|---|---|
| `flow.models.ts` | The definition as a TypeScript union on `type`, plus `Flow`, `FlowSummary` and `SaveFlowRequest`. |
| `flows.service.ts` | `httpResource`s for the list and one flow; POST to hatch, PUT to save. |
| `flow-graph.ts` | Every change to a flow as a pure function that returns a new definition: add, move, connect (one line per output), remove a step with its lines, remove a line. Also each kind's ports, the geometry (anchors, S-curves) and the view maths (zoom around a point, fit). The trigger can never be removed or connected into. |
| `flows-page.*` | Cards (bird, name, last edit, Draft/Live pill), "Hatch a new bot" with an inline name form, and the egg empty state. |
| `flow-builder-page.*` | Loads the flow once, then owns the draft in a `linkedSignal`. Autosave runs 800 ms after the last change, one save at a time: changes made while a save is out go in the next one. It saves on leaving the page too. Top bar: back, the name as an editable title, the Draft pill and the save state. |
| `flow-canvas.*` | The hand-rolled canvas. One gesture at a time (pan, move a step, draw a line), all captured on the viewport. A line is dropped on whichever card is under the pointer (`elementFromPoint` → `data-node-id`). Wheel zooms around the cursor; there are zoom buttons and Fit. Delete/Backspace and Escape work while the canvas has focus. Palette steps arrive by native HTML drag and drop. |
| `flow-node-card.*` | One step: the badge, the label, ports on the title row, keyword chips or a message bubble. Its width (260) and title row (port at 30 from the top) match `NODE_WIDTH` and `PORT_OFFSET_Y`, so lines are drawn without measuring the DOM. |
| `node-palette.*` | Send message, to drag in or click (it then lands in the middle of the view). |
| `node-inspector.*` | Trigger: add a keyword ("is exactly" / "contains"), switch its match, remove it. Send message: the text (counted against 4096) and buttons that insert `{{contact.name}}` / `{{contact.phone}}` at the cursor. |

The shell's `.content` loses its padding and width cap while the builder is open (`:has(hatch-flow-builder-page)` in `app.scss`). Under 960 px the builder stacks: canvas, inspector, palette.

### Slice 2: publish and turn off (done 2026-12-10)

Tests: `FlowCheckerTests` 13, `FlowPublishTests` 9, `FlowVersionTests` 8, frontend 111.

**Staging check, 2026-12-10, in Brave.** The deploy also carried the parallel session's uncommitted 007 work, as agreed.
- An empty Send message added to Welcome Bot without a line: Publish refused, with the banner, the red ring and "!" on that step, and both messages in the inspector ("Type the message this step sends.", "This step never runs…").
- With that step deleted, Publish went live and the celebration showed. The engine stored the new version as live and the older one as not live.
- Turn off set every version not live in the engine. Publishing again made the next version, live.
- The Flows page shows Welcome Bot as Live.
- The version numbers ran 1 to 3, not 1 to 2: your account had published and turned off v1 (14:38:04 and 14:38:08 UTC in platform-service's log) just before the check started. Both databases and both logs agree with every step.
- Left live on staging: Welcome Bot v3 (keywords hi, hello, menu), ready for slice 3.

- **shared-events:** `FlowPublished` and `FlowUnpublished` sit in `com.hatch.events` with the other events, not in `events.flow`, which keeps only the definition.
- **platform-service:** `V3__flow_versions.sql`. `FlowChecker` (pure, one static `check`) holds every rule from the plan, plus duplicate step IDs and a keyword with no match type. Ports per step type are a `switch` on the sealed `FlowNode` (`outputsOf`), so 010's Condition won't compile until it's listed. Loops and unreachable steps come from one depth-first walk from the trigger. Keywords are compared `strip().toLowerCase(ROOT)` (`FlowChecker.normalized`); the engine must match the same way in slice 3. `PublishService` (separate from `FlowService`, which stays the drafts) publishes or unpublishes and sends the event just before commit, as the inbox does with replies. The other live bots' keywords come from one JPQL join (`findLiveFlowsOtherThan`), still workspace-filtered. `MessagingConfig` gets the JSON converter: platform-service publishes for the first time. The 400 carries `problems` as a `ProblemDetail` property.
- **flow-engine:** `V1__flow_versions.sql` holds only `flow_versions`; runs and `processed_messages` come with slice 3 (V2), as slice 1 did with `flows`. `tenancy/` copied from inbox-service. `FlowVersionService` applies the live rules. A `flow.unpublished` that overtakes its `flow.published` (separate queues) throws, so the retry finds the version a second later. Queues with dead letters and listener retry, as in the inbox.
- **frontend:**
  - Top bar: the pill reads "Live · v2" or "Draft" and pops once when the bot goes live. Publish reads "Publish changes" once the bot is live, and Turn off shows only while it's live. Both buttons are disabled while either request is out.
  - Publish saves any change still waiting for its autosave first (`whenSaved`), so it always publishes what's on screen. If that save fails, the Publish is dropped and the save error explains why.
  - A failed save now leaves the draft marked unsaved (`dirty = true`), so the next change, Publish or leaving the page sends it again. Before this, a failed save was forgotten until the next edit.
  - A refused Publish: each step with a problem gets a red ring, a "!" badge and a shake. The first such step is selected, and the inspector lists its messages under "Fix before publishing". A banner under the top bar holds the problems that belong to no step.
  - A step's marks go as soon as it changes, or a line is drawn to or from it. Publish checks the whole bot again anyway.
  - The sorting of problems is pure functions in `flow-problems.ts`, like `flow-graph.ts`. Any other failure (502, network) shows one plain message.
  - `PublishCelebration`, an overlay opened by a successful Publish. The egg rocks and bursts, the bird pops out at about 0.6 s, confetti falls, then the words rise in. Version 1 reads "Welcome Bot hatched!"; a later one reads "Welcome Bot v3 is live!". It closes from its button, Escape or a click outside.
  - The celebration focuses its panel, not the button, so no focus ring flashes after a mouse click on Publish (see the frontend gotcha on `focus()`). The confetti is spread by fixed steps, not at random, so every run looks the same. With reduced motion, the bird and the words just appear.
  - Specs: 10 new in `flow-builder-page.spec.ts`, 2 in `node-inspector.spec.ts`, 6 in `publish-celebration.spec.ts`. The animation itself hasn't been seen yet: the builder needs sign-in, so it gets checked on staging.

### Slice 3: the bot answers (done 2026-12-10)

Tests: `BotAnswersTests` 10, `TriggerMatcherTests` 9, `MessageTextTests` 4. With `FlowVersionTests`, flow-engine has 32.

**Staging check, 2026-12-10, with the simulator's pretend phone in Brave** (Robin Fields writing to Sunny Side Bakery, Welcome Bot v3 live):
- "hi" got "Hi Robin Fields! We're open 8 to 6, Monday to Saturday." two seconds later, and the phone showed it read.
- "HI " got the same answer.
- "goodbye" got nothing: the engine logged "starts no flow".
- Both runs are stored `COMPLETED` on version 3, and the connector sent each answer's message ID once.
- After Turn off, "hi" got nothing.
- Published again afterwards: Welcome Bot v4 is live on staging, ready for slice 4.
- The inbox's dead letters are as expected until slice 4: 2 in `inbox-service.message.sent.dlq`, 6 in `.message.status.dlq`. The engine's dead-letter queues are empty.

- **flow-engine, `V2__flow_runs.sql`:** `flow_runs` (workspace-scoped, with a foreign key to the exact `flow_versions` row it ran) and `processed_messages` (wamid, not scoped, as in the connector).
- **`flow/LiveFlows`:** the one public way into `flow/` from `run/`. It reads the live versions oldest-published first and parses each definition. `LiveFlow` is a public record with `trigger()`. Parsing on every incoming message is fine for now; it's the first place to cache if it ever shows up.
- **`run/IncomingMessages`,** in one transaction inside `WorkspaceScope`:
  - non-text is skipped before anything is written
  - dedupe is insert-first (`ProcessedMessages`), so a message that starts nothing is recorded too, and a later redelivery can't start a flow that went live in between
  - `TriggerMatcher` picks the flow
  - `FlowRunner` runs it
- **`TriggerMatcher`** (pure, static): normalises exactly like `FlowChecker.normalized`. Exact beats contains across all flows; a tie goes to the first flow in `LiveFlows`' order. A blank keyword is skipped: as "contains" it would match every message.
- **`FlowRunner`:** follows lines from the trigger's `next` through a map of (step, output) → step. Each step type is a `case` of a `switch` on the sealed `FlowNode`, and returns the output it leaves by. A problem in the flow itself (a line into the trigger, a line to a missing step, more than 50 steps) throws `FlowRunFailedException`, caught once in `start` to store the run as `FAILED` with the reason. Any other exception (RabbitMQ, database) rolls the whole message back, dedupe row included, so the listener's retry handles it again.
- **`SendMessageStep`:** renders `{{contact.name}}` (falls back to "there") and `{{contact.phone}}` (`+` and the WhatsApp ID) with `MessageText`, then publishes `message.send` on the number the customer wrote to. The message ID is a name-based UUID of wamid, step ID and step number, so a retry after a rollback sends the same IDs, and the connector skips the ones it already sent.
- **Until slice 4, the inbox dead-letters bot messages' `message.sent` and `message.status`:** `ReplyService` only knows agents' replies, throws for any other message ID, and after its retries the event lands in `inbox-service.message.sent.dlq` / `.message.status.dlq`. Slice 4 stores bot messages from `message.send` first. The dead letters from the slice 3 check can be purged then.

## Problems faced

### 2026-12-10: The simulator has no "Deliver again"
**Problem:** slice 3's staging check planned to press "Deliver again" on a simulator message to prove the engine answers a duplicate once. The simulator has no such button.
**Why:** the plan assumed a feature 006 never built. A duplicate from Meta stops at the connector's own dedupe anyway, so the engine's only sees RabbitMQ redeliveries.
**What we did:** left it to `BotAnswersTests.answersAMessageDeliveredTwiceOnce`, which sends the same `message.received` twice through RabbitMQ. A "Deliver again" button is a small simulator follow-up if we want it by hand.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

## Bugs fixed

### 2026-12-10: Text typed right after "+ Customer's name" was lost
**Symptom:** on staging, typing "Hi ", pressing "+ Customer's name" and typing "! We're open 8 to 6…" saved "Hi {{contact.name}} open 8 to 6…": the first characters after the insert were gone.
**Cause:** the insert button took the focus on mousedown, and the token only reached the text box when Angular re-rendered its `[value]`. Keystrokes in between went to the button, or into the old text.
**Fix:** the insert buttons cancel `mousedown`, so the focus stays in the message. `insert()` writes the token into the text box itself with `setRangeText(…, 'end')`, which leaves the cursor after it, and then emits the new text. No more waiting for a render (`afterNextRender` is gone).
**Test:** `node-inspector.spec.ts`: the token is in the text box with the cursor after it as soon as the button is clicked, and pressing the button doesn't take the focus.

### 2026-12-10: Every click on the canvas drew the keyboard focus ring
**Symptom:** on staging, clicking a step, a line or the background put a purple ring around the whole canvas.
**Cause:** `FlowCanvas.capture()` called `viewport.focus()`, and Chrome treats focus set from script as keyboard focus, so `:focus-visible` matched.
**Fix:** no more `focus()` call. The viewport has a `tabindex`, so a press focuses it anyway (Delete and Escape still work), as mouse focus, without the ring. Tabbing to the canvas still shows it.
**Test:** none in jsdom, which doesn't model `:focus-visible`. Checked by hand on staging in Brave: clicking a step or the background no longer shows the ring.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

## Testing

Run from `services/`: `./mvnw -pl platform-service -am verify` (not the whole build: the parallel session's connector and simulator work is in the same tree). From `frontend/`: `npx ng test --watch=false`.

- **platform-service, `FlowApiTests`** (through the API, real Postgres): a new bot starts with a trigger and a trimmed name; a draft saved with typed steps comes back the same; the list is newest-edited first; another workspace gets 404 and an empty list; no name, an unknown step type and a missing list of steps are each refused with 400.
- **frontend, `flow-graph.spec.ts`:** joining, re-joining (one line per output), refused lines (to itself, into the trigger, from a port the step lacks), removing a step takes its lines, the trigger can't be removed, new steps in whole units, line geometry, zoom keeps the cursor's point, fit never zooms past 100%.
- **frontend, `flows-page.spec.ts`:** the egg, cards linking to the builder, hatching opens the builder, the server's reason when hatching fails.
- **frontend, `flow-builder-page.spec.ts`:** opens with its steps and line; saves only after 800 ms of quiet; a palette click adds, selects and saves a step; a change made during a save goes in the next one; a failed save shows why; another workspace's bot shows "This bot isn't here".
- The gestures (dragging, drawing lines, zooming) aren't unit-tested. They're checked by hand on staging.
- **flow-engine, `BotAnswersTests`** (from `services/`: `./mvnw -pl shared-events,flow-engine verify`; events in and out through real RabbitMQ, a workspace per test): answers "hi" with the rendered text on the same number; "HI " too; "goodbye" gets nothing and no run; a message delivered twice is answered once; nothing after the flow is turned off; the run is stored `COMPLETED` with its version, contact and wamid; two steps answer in order with different message IDs; a line back into the trigger fails the run with a reason; a step looping on itself stops after 50 answers as `FAILED`; a message without a workspace goes to the dead-letter queue.
- **flow-engine, `TriggerMatcherTests` and `MessageTextTests`:** plain unit tests for matching (case, spaces, exact vs contains, ties, blank keywords) and for filling in the contact's name and phone.

## Decisions

- [2026-12-10: The flow builder's canvas is hand-rolled](../../decisions.md)
- [2026-12-10: The flow definition's records live in shared-events](../../decisions.md)

## Follow-ups

- A step added by clicking in the palette can land on top of an existing card (seen on staging: the new Send message covered half of the old one). The nudge in `FlowCanvas.visibleCentre()` only spreads new steps from each other, not from what's already on the canvas.

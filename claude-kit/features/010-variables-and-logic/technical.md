# 010 Variables and logic: technical

> **Status:** done · **Services:** frontend, platform-service, flow-engine, shared-events · **Started:** 2026-12-10 · **Done:** 2026-12-10
> Business side: [product.md](product.md)

## Summary

Bots that hold a conversation. Slice 1 is the clean-up 009's close-out review asked for: node and edge everywhere in code, one inspector and one card body per node type, autosave in its own class, and flat templates. Then four node types: **Ask question** (sends a question, waits for the reply, keeps it in a variable), **Condition** (yes/no on a variable), **Set variable**, and **Parse** (a number, an email or a yes/no out of a variable, found/not found). Runs can now wait: a run that asked a question is stored `WAITING` with its variables, and the customer's next message resumes it instead of matching triggers. `{{vars.name}}` works in every text. The builder gets a variables panel. Loops become legal when they pass through an Ask question.

## Plan

### Approach

**Slice 1: the clean-up** (no change on screen):

- **Node and edge in code** (decisions.md, 2026-12-10). Rename the builder's identifiers: `moveStep` → `moveNode`, `changeStep` → `changeNode`, `problemsByStep` → `problemsByNode`, `stepProblems` → `nodeProblems`, `addStepInView` → `addNodeInView`, `dropStep` → `dropNode`, `drawLine` → `drawEdge`, `lineSelected` → `edgeSelected`, and the like. In flow-engine: `stepsById` → `nodesById`, `linesByExit` → `edgesByExit`, `stepAfter` → `nodeAfter`, `runStep` → `runNode`. Labels, hints and error messages keep step and line. `SendMessageStep` keeps its name: it's the class that runs a Send message node, and the `*Step` classes become the engine's word for "runs one node type".
- **One inspector and one card body per node type.** `NodeInspector` keeps the head, the problems box and a `@switch (node().type)` over `TriggerInspector` and `SendMessageInspector`. `FlowNodeCard` keeps the head and ports, with a `@switch` over `TriggerCardBody` and `SendMessageCardBody`. `asTrigger()` / `asSendMessage()` and `isTrigger()` go away. Each new node type then adds two small components and two `@case` lines.
- **`DraftAutosave`**, a plain class in `flows/` that `FlowBuilderPage` owns: `changed(definition)`, `whenSaved()`, `state` (a signal: saved, saving, unsaved, failed), and the timer, in-flight and dirty bookkeeping. The page keeps editing and publishing. The existing page specs keep passing unchanged, because they test through the page.
- **Flat templates.** No control flow nested more than one level: `@for … @empty` for empty states, computed flags, and a component where a block needs its own logic. `flow-builder-page.html` gets `BuilderAlerts` and `InspectorPanel`. `chat-view.html`'s message becomes `ChatBubble` (005's code, agreed as part of this clean-up).

**Variables.** A run keeps its variables as a map of name → text (`flow_runs.variables`, JSONB). Names are letters, digits and `_`, starting with a letter, at most 40 characters. Every value is text; Condition and Parse read numbers out of it when they need one. `{{vars.name}}` renders the value, or nothing if it isn't set. `MessageText` already renders `{{contact.*}}` and grows `{{vars.*}}`. Variables belong to one run: answers kept on the contact come later (see Assumptions).

**New node types** (records in `com.hatch.events.flow`, one more line each in `@JsonSubTypes`):

| Node | Fields | Outputs | What it does |
|---|---|---|---|
| `askQuestion` | `text`, `variable` | `next` | Sends `text` (rendered) through `message.send`, then the run waits. The customer's next text message is stored in `variable`, and the run carries on from `next`. |
| `condition` | `variable`, `operator`, `value` | `yes`, `no` | Compares the variable with the value. Operators: `IS`, `IS_NOT`, `CONTAINS`, `IS_EMPTY`, `IS_NOT_EMPTY`, `GREATER_THAN`, `LESS_THAN`. Text comparisons are trimmed and case-insensitive, like keywords. The number comparisons take the first number in the variable; none means `no`. |
| `setVariable` | `variable`, `value` | `next` | Stores the rendered `value` (placeholders allowed) in `variable`. |
| `parse` | `source`, `kind`, `variable` | `found`, `notFound` | Looks in `source` for a `NUMBER` (first number, `4`, `4.5`, `1,200`), an `EMAIL`, or a `YES_NO` ("yes", "y", "yeah", "sure", "ok" → `yes`; "no", "n", "nope" → `no`; a "not" before them isn't found, see slice 5). Stores what it found in `variable` and leaves by `found`, or by `notFound`. |

Each gets a `case` in `FlowRunner`'s `switch` and its own `*Step` class, as Send message has.

**Waiting runs (flow-engine).** `IncomingMessages` for a text message, in one transaction inside `WorkspaceScope`, after dedupe:

1. Look for this contact's `WAITING` run on this number, locked (`SELECT … FOR UPDATE`).
2. If it waited more than 24 hours (the reply window), end it `EXPIRED` and go on as if there were none.
3. If there is one: store the text in the Ask question's variable, and carry on from its `next`.
4. If not: match triggers and start a run, as in 009.

`FlowRunner` walks until a node waits, the path ends or the 50-node cap hits (per message, as now). A run that waits is saved `WAITING`, with `waiting_node_id`, `waiting_since` and its variables. A partial unique index allows one `RUNNING` or `WAITING` run per contact and number, so two messages racing to start a run can't both win: the loser's transaction fails, the listener retries, and the retry finds the waiting run.

Turning a bot off ends its waiting runs `CANCELLED` (`FlowVersionService.turnOff`), so the customer's next reply gets no bot answer. Publishing a new version leaves waiting runs on their version. A non-text reply doesn't move a waiting run (the engine still skips non-text); the inbox shows it.

**Checks before publishing** (`FlowChecker`, added to 009's):

- Each new node type: its fields present, its text within 4096 characters, variable names valid, the operator's value present (and a number for `GREATER_THAN` / `LESS_THAN`).
- A variable used anywhere (`{{vars.x}}` in a text, a Condition's or Parse's variable) must be set by some Ask question, Set variable or Parse in the flow: "No step keeps a value called guests."
- **Loops:** allowed only through an Ask question. The check looks for cycles in the flow with the Ask question nodes' outgoing edges left out, because those wait for the customer.

**The builder.**

- A card and an inspector per new type (after slice 1, two small components each). Condition's card has two output dots labelled yes and no; Parse's has found and not found. `flow-graph.ts` already places several ports per node by index.
- `+ <variable>` insert buttons in every text, next to `+ Customer's name`.
- **Variables panel** (slice 4): a section under the palette listing every variable in the flow, with the nodes that set it ("set by: How many people?, Parse") and an insert button, plus the contact's name and phone. A Condition's or Parse's variable is picked from the same list.

Rejected:

- **Answers kept on the contact** (`contact.updated` to inbox-service, as inbox-service.md left open): useful, but it adds an event, a second store of truth and a privacy question. Later, when a flow needs to remember someone across conversations.
- **A scheduler that expires waiting runs:** nothing has to happen at the 24-hour mark itself, because a send then would be refused anyway. Expiring on the next message is enough until 011's Delay needs a scheduler.
- **Validation inside Ask question** ("expect a number, else ask again"): convenient, but it hides a loop inside a node. Parse plus a line back to the question shows the retry on the canvas and gives Parse to every other variable too.
- **An expression language for Condition:** user input evaluated as code (009 already ruled out SpEL). Fixed operators instead.
- **Several rules in one Condition (and/or):** more UI for a case two chained Conditions already cover.
- **Dates in Parse:** formats and time zones vary too much for a first version.

### Changes per service

| Service | Change |
|---|---|
| shared-events | `AskQuestionNode`, `ConditionNode` (with an `Operator` enum), `SetVariableNode`, `ParseNode` (with a `Kind` enum) in `com.hatch.events.flow`, each in `@JsonSubTypes`. No new events. |
| platform-service | `FlowChecker`: the new nodes' rules, their outputs in `outputsOf`, the variable rule, the loop rule through Ask question, valid variable names. `FlowService.checkedShape` refuses nulls inside the new nodes as it does for keywords. |
| flow-engine | `V3__waiting_runs.sql`. `FlowRun`: `WAITING`, `CANCELLED`, `EXPIRED`, variables, `waitingNodeId`, `waitingSince`. `IncomingMessages`: waiting run first. `FlowRunner`: start and resume, wait, the new `case`s. `AskQuestionStep`, `ConditionStep`, `SetVariableStep`, `ParseStep`. `MessageText`: `{{vars.*}}`. `FlowVersionService.turnOff` cancels waiting runs. Renames from slice 1. |
| frontend | Slice 1: the renames, `TriggerInspector`, `SendMessageInspector`, `TriggerCardBody`, `SendMessageCardBody`, `DraftAutosave`, `BuilderAlerts`, `InspectorPanel`, `ChatBubble`. Then a card body and an inspector per new type, port labels, variable insert buttons, `VariablesPanel`. `flow.models.ts` and `flow-graph.ts` (`NODE_KINDS`, `OUTPUT_PORTS`) learn the new types. |
| inbox-service, whatsapp-connector, gateway | Nothing. A question is a bot message like any other. Slice 1 only moves 005's chat bubble into its own component. |

### Data

**flow-engine, `V3__waiting_runs.sql`:**

- `flow_runs.variables` JSONB `NOT NULL DEFAULT '{}'`.
- `flow_runs.waiting_node_id` VARCHAR(64) and `waiting_since` TIMESTAMPTZ, both null unless `WAITING`.
- `status` gains `WAITING`, `CANCELLED` and `EXPIRED`. It's a plain VARCHAR(20) with no check constraint, so no column change.
- A partial unique index on `(workspace_id, phone_number_id, contact_wa_id) WHERE status IN ('RUNNING', 'WAITING')`.

platform-service: nothing. Definitions are JSONB already.

### Events and APIs

- `flow.published`: same event, but the definition can hold the four new node types. The engine must know them before platform-service publishes one, so both deploy together (one deploy ships everything anyway). Update shared-events.md when slice 2 lands.
- No new events or REST endpoints. Run history and a view of waiting runs come later (`/api/runs` in flow-engine.md).

### Slices

1. [x] **A clean builder.** The four structural fixes from 009's review (above). Nothing changes on screen.
   - Frontend: renames, per-type inspector and card body, `DraftAutosave`, flat templates, `BuilderAlerts`, `InspectorPanel`, `ChatBubble`.
   - flow-engine: renames.
   - **Check:** all of 009's tests pass unchanged (only renamed identifiers), plus specs for `DraftAutosave` on its own. On staging the builder, the Flows page and the inbox look and work as before.
2. [x] **Ask question.** The bot asks, waits and remembers. **Done 2026-12-10.**
   - shared-events: `AskQuestionNode`. platform-service: its checks, variable names, the variable-is-set rule for `{{vars.x}}`, loops through Ask question.
   - flow-engine: `V3`, waiting runs, resume, expiry, cancel on turn off, `{{vars.*}}`, the partial unique index.
   - Frontend: the Ask question card (with its "waits for the reply" mark) and inspector, `+ <variable>` buttons in texts.
   - **Check on staging, with the simulator:** "hi" → "What's your name?" → "Sam" → "Nice to meet you, Sam!". Turning the bot off while it waits: the reply gets nothing. Two quick messages from the pretend phone get one run.
3. [x] **Condition.** Yes and no. **Done 2026-12-10.**
   - shared-events: `ConditionNode`. platform-service and engine: its rules and `ConditionStep`. Frontend: the card with yes/no dots, the inspector.
   - **Check:** "Would you like the menu?" → "yes" gets the menu, "no thanks" gets "OK!". Anything else loops back to the question.
4. [x] **Set variable and the variables panel.** **Done 2026-12-10** (4a Set variable, 4b the panel).
   - shared-events: `SetVariableNode`. platform-service and engine: its rules and `SetVariableStep`. Frontend: its card and inspector, `VariablesPanel`, a variable picker in Condition.
   - **Check:** the panel lists each variable with where it's set; inserting one puts `{{vars.x}}` at the cursor; a Set variable value shows up in a later message.
5. [x] **Parse.** **Done 2026-12-10.**
   - shared-events: `ParseNode`. platform-service and engine: its rules and `ParseStep`. Frontend: the card with found/not found, the inspector.
   - **Check:** the table-booking bot from product.md: "we'll be 4 of us" → "Great, a table for 4!", "lots" → "Sorry, I didn't catch a number…" and the question again, "12" → "please call us".

### Assumptions

- **Numbered 010** as the board planned; 011 (WhatsApp actions) follows.
- **Slice 1 shows nothing on screen.** It goes first anyway, as agreed at 009's close, so the new node types land on the per-type structure.
- **"Parse" means finding a value in text** (a number, an email, yes/no) with found/not found exits. The board only named it; this reading keeps it separate from Ask question and reusable on any variable.
- **Variables live on the run,** not the contact. inbox-service.md's open question (`contact.updated`) stays open until a flow needs to remember someone across conversations (decisions.md, 2026-12-10).
- **A waiting run takes the customer's next text message,** even if it matches another bot's keyword. No escape word yet ("STOP" is still an open question in flow-engine.md).
- **A waiting run expires after 24 hours,** checked when the next message comes. The customer's next message then matches triggers as usual.
- **Turning a bot off cancels its waiting runs; publishing a new version doesn't.** This answers flow-engine.md's open question (decisions.md, 2026-12-10).
- **One run per contact and number** at a time, across all bots.
- **Values are text,** at most 1000 characters each and 50 variables per run; Condition and Parse read numbers out of text.
- **No human takeover yet** (011): the bot keeps waiting even if a person replies in the inbox meanwhile.

### Risks

- **Concurrency on waiting runs:** two messages from one contact at the same moment. The lock and the partial unique index make it safe, but the second message of a racing pair can become the answer to the question the first one triggered ("hi", "hi" → name = "hi"). Acceptable; worth a test so we know the behaviour.
- **Slice 1 is a broad refactor** across the builder and the inbox with no visible result. Keep it mechanical, lean on the existing specs, and keep it to one sitting.
- **Multi-exit cards:** port labels and line drawing for two outputs (yes/no, found/not found) in the hand-rolled canvas. `outputAnchor` already spaces ports by index; the card's layout must match it.
- **Deploy order:** a new node type published before the engine knows it would fail to parse in the engine and dead-letter. Both always deploy together; a test that every `@JsonSubTypes` name has an engine `case` is free (the sealed `switch` already won't compile without one).
- **Parse rules are guesses** ("1,200" vs "1.200", "yeah nah"). Keep them small, list them in the inspector, and test each.
- **Size:** five slices. If it drags, Parse moves to 011.

## Implementation notes

### Slice 1: a clean builder (2026-12-10)

Nothing changes on screen; checked on staging against 009.

- **Node and edge.** flow-engine: `nodesById`, `edgesByExit`, `nodeAfter`, `runNode`, `Exit(nodeId, port)`. platform-service's `FlowChecker` too (`nextNodes`, `checkNode`), which the plan didn't list. Frontend: `applyMove`, `connectNodes`, `dropNode`, `addNodeInView`, `addNodeAt`, `changeNode`, `nodeProblems`, `problemsByNode`, `NewEdge`, `EdgeStart`, `edgeStarted`, `edgeDrawn`, `edgePathsOf` and `EdgePath` (were `linesOf` and `Line`), the canvas's `edge` gesture. Comments say node and edge; labels, error messages and CSS classes (`.line-stroke`, `.remove-line`) keep step and line, because people see them. `SendMessageStep` and `MAX_STEPS` keep their names: a step is one node run (a comment in `FlowRunner` says so).
- **One inspector and card body per type.** `NodeInspector` keeps the title, the problems box and Delete, with a `@switch` on the type over `TriggerInspector` and `SendMessageInspector`. `FlowNodeCard` keeps the title row and ports, with a `@switch` over `TriggerCardBody` and `SendMessageCardBody`. A `@let` holds the node so each `@case` sees the narrowed type; template inputs are type-checked (a wrong `[node]` fails the build, tried on purpose), so the compiler holds each case to its own node type. `asTrigger()`, `asSendMessage()`, `isTrigger()`, `keywordsOf()` and `messageOf()` are gone. Two small additions the plan didn't name: `NODE_KINDS` gained an `icon` (SVG path), so the card and the palette draw each kind's badge without a type check, and `isRemovable(node)` in `flow-graph.ts` says whether Delete shows (used by `removeNode` too). The inspectors' shared field styles live in `flows/_inspector-fields.scss`, which each type's inspector `@use`s; it's the project's first SCSS partial.
- **`DraftAutosave`** (`flows/draft-autosave.ts`), a plain class the page creates with its save call: `changed(draft)` takes the name and definition, `whenSaved(saved, failed)` (Publish passes what to do if the save fails, which was the page reaching into the save before), `flush()` for leaving the page, `state` and `error` as read-only signals. The state `waiting` is now `unsaved`. `AUTOSAVE_DELAY_MS` moved with it, so the page spec imports it from there: its only change.
- **Flat templates.** `BuilderAlerts` (the bars under the top bar, with the problems title worked out from the problems) and `InspectorPanel` (node inspector, line panel or tips) come out of `flow-builder-page.html`; the page lost `botProblems`, `problemsTitle`, `nothingSelected` and `hasProblems`. 005's chat message is `ChatBubble` with the selector `li[hatch-chat-bubble]`, so the `<li>` is the component and the chat stays a plain list; it works out its own body, sender and flags from the `InboxMessage`, so `ChatView's` items are just days and messages. No template in `flows/` or `inbox/` now nests control flow more than one level (measured with a small script; `@switch` and its `@case` count as one).

### Slice 2: Ask question, backend (2026-12-10)

The frontend half is in the next section, and the staging check is under Testing.

- **shared-events:** `AskQuestionNode(id, position, text, variable)`, in `@JsonSubTypes` as `askQuestion`.
- **platform-service, `FlowChecker`:** a question needs text and a valid name (a letter, then letters, digits or `_`, at most 40). At most 50 names per bot. Every `{{vars.x}}` in a text needs some step that keeps `x`, anywhere in the flow, not necessarily on the path before it. Loops are looked for depth first with the questions' outgoing edges left out, so a loop through a question passes and any other loop is refused.
- **flow-engine:**
  - `V3`: `variables` JSONB, `waiting_node_id`, `waiting_since`, and the partial unique index `flow_runs_one_active_per_contact`.
  - `FlowRun`: `waitFor`, `answered`, `cancelled`, `expired`. Values are cut at 1000 characters, and the map is replaced rather than changed in place, so Hibernate sees the change.
  - `IncomingMessages`: after dedupe, it takes the contact's `WAITING` run, locked. A run that waited longer than `REPLY_WINDOW` (24 hours) ends `EXPIRED` and is flushed before a new run is inserted, so it leaves the index first.
  - `FlowRunner.start` saves and flushes the new run before walking, so a second active run fails on the index before it sends anything. `resume` loads the run's own version (`LiveFlows.version`, `LiveFlow.question`), keeps the answer, and carries on from the question's `next`. The walk stops as soon as the run is waiting.
  - `AskQuestionStep` sends like a Send message, then the run waits. The sending moved out of `SendMessageStep` into `OutgoingMessages`, which both steps share, and the message-ID rule is unchanged.
  - `WaitingRuns.cancelAll`, called from `FlowVersionService.turnOff`, cancels the waiting runs of the version turned off and every older one.
  - `MessageText` fills `{{vars.x}}` (with `quoteReplacement`, so a `$` in an answer stays a `$`), and leaves it empty when the run kept nothing.
- **Ordering:** the listener has one consumer, so one engine handles a contact's messages one at a time. The unique index is the backstop for more consumers or instances, and no test forces that race.

### Slice 2: Ask question, frontend (2026-12-10)

- **Model and kinds:** `AskQuestionNode` in `flow.models.ts` (`text`, `variable`). `NODE_KINDS.askQuestion` uses a question-mark badge, and the palette now offers it after Send message. One `next` port.
- **`keptVariables(definition)`** in `flow-graph.ts` gives the questions' answer names, once each and sorted, leaving out empty or invalid ones. `isVariableName` is the same rule as `FlowChecker`'s `VARIABLE_NAME`. `FlowBuilderPage` computes them from the draft, and they pass through `InspectorPanel` and `NodeInspector` to each inspector.
- **`MessageTextField`** (new) is the textarea, its insert buttons and the count, taken out of `SendMessageInspector` now that a second node type sends text. Its buttons are the customer's name, the customer's number, then one per kept answer (`+ guests` inserts `{{vars.guests}}`). It keeps 009's focus rules: `mousedown` is cancelled and `setRangeText` is used. Each button carries `data-token`, so specs can find it.
- **`AskQuestionInspector`:** the question in a `MessageTextField`, and "Keep the answer as". A name that isn't valid turns the field red and explains the rule as soon as it's typed. An empty name is left to Publish ("Name the answer…"). The name isn't trimmed, so what's in the box is what's saved, and a space is flagged.
- **`AskQuestionCardBody`:** the question as a bubble, and the "waits for the reply" mark (an hourglass) with the answer's name as a chip.

### Slice 3: Condition (2026-12-10)

- **shared-events:** `ConditionNode(id, position, variable, operator, value)`, in `@JsonSubTypes` as `condition`. `Operator` is `IS`, `IS_NOT`, `CONTAINS`, `IS_EMPTY`, `IS_NOT_EMPTY`, `GREATER_THAN`, `LESS_THAN`.
- **platform-service, `FlowChecker`:** outputs `yes` and `no`. A condition needs an answer to check, an operator, and a value unless it checks for empty; the number comparisons need a number (`-?\d+(\.\d+)?`). The answer it checks must be kept by some step, like `{{vars.x}}` in a text. Loops still have to pass through a question, so "no → back to the question" passes and a condition looping to itself is refused.
- **flow-engine, `ConditionStep`:** reads the run's value (empty when nothing was kept) and returns `yes` or `no` as the exit. Text is compared with `TriggerMatcher.normalized` (trimmed, case ignored), which went from private to package-private for it. The number comparisons read the first number in the answer ("we're 4" is 4); no number means both are false, so the run goes along `no`. A value that isn't a number fails the run with the node's ID; `FlowChecker` stops that at publish, so it only guards old or hand-made definitions.
- **Frontend:**
  - `ConditionNode` and `ConditionOperator` in `flow.models.ts`. `NODE_KINDS.condition` (a fork badge), last in the palette. `CONDITION_OPERATORS` gives each operator a label that reads as part of a sentence ("is more than"); `comparesWithValue` and `comparesNumbers` match `FlowChecker`.
  - **Ports:** each output dot sits at `28px + 30px × index` through a `--port-index` custom property, which is `outputAnchor`'s `PORT_OFFSET_Y × (index + 1)`. A spec pins the anchors, the yes at 30 and the no at 60. Cards with more than one output label their dots (YES, NO); one-output cards stay as they were. A condition card has extra right padding so the labels don't sit on the text.
  - `ConditionCardBody` reads as a sentence: the answer as a chip, the operator, the value.
  - `ConditionInspector`: "Check the answer" picks from `keptVariables` (so slice 4's "variable picker in Condition" is already done for answers; Set variable's names will join the same list). "If it…" picks the operator. "…this" is hidden for the emptiness checks and asks for a number pad for the number ones. The hint explains the matching rule for the chosen operator. A name no step keeps any more stays on the list rather than silently changing the choice; Publish then says what to fix. With no answers kept yet, it says to add an Ask question first.

### Slice 4a: Set variable (2026-12-10)

Slice 4 is split in two sittings: Set variable end to end first, then the variables panel.

- **shared-events:** `SetVariableNode(id, position, variable, value)`, in `@JsonSubTypes` as `setVariable`. One `next` output.
- **platform-service, `FlowChecker`:** the name follows the answer-name rule, with its own wording ("Name the value…", "A value's name…"): `checkVariableName` now takes the two messages. The value can't be blank and is at most `MAX_VALUE_LENGTH` (1000, the engine's `FlowRun.MAX_VALUE_LENGTH`). Its name counts as kept, so `{{vars.x}}` and Conditions accept it. `{{vars.x}}` inside its value is checked like a message's text. It doesn't wait, so a loop through it alone is still refused.
- **flow-engine, `SetVariableStep`:** fills in the value with `MessageText.render` (contact details and other kept values, so `name = Dr {{vars.name}}` reads the old answer), then `FlowRun.keep`. Sends nothing. A blank name fails the run with the node's ID; `FlowChecker` stops that at publish.
- **Frontend:**
  - `SetVariableNode` and `MAX_VALUE_LENGTH` in `flow.models.ts`. `NODE_KINDS.setVariable` (a pencil badge), last in the palette.
  - `keptVariables` now takes Set variables' names too, so the insert buttons and the Condition's list get them with no other change. The Condition's empty note says "Add an Ask question or a Set variable…".
  - `MessageTextField` gained a `maxLength` input (default `MAX_MESSAGE_LENGTH`), so the value uses the same field, insert buttons and count, limited to 1000.
  - `SetVariableInspector`: "Keep a value as" with the same as-you-type name check as Ask question, then "Value". The name field is a copy of `AskQuestionInspector`'s (input, error, hint, a few lines of SCSS); a third copy (Parse) is the time to make it a component.
  - `SetVariableCardBody`: "greeting = Hello {{contact.name}}", the value clamped to two lines.

### Slice 4b: the variables panel (2026-12-10)

- **`keptValues(definition)`** in `flow-graph.ts`: each valid name, sorted, with the steps that set it in the flow's order. `keptVariables` is now its names, and `FlowBuilderPage` computes `keptValues` once and derives `variables` from it.
- **`VariablesPanel`** under the palette, inside its scrolling column: `NodePalette` gained an `<ng-content />` after its list, and the page projects the panel into it, so the builder's grid didn't change. It lists the customer's name and number (robin chips), then each kept value (yolk chips) with "Set by How many of you?, Set variable": a question by its text cut at 28 characters, or "Ask question" while it has none. With nothing kept yet it says how to keep one.
- **Inserting across the page: `TextInsertion`**, a service `FlowBuilderPage` provides (one per page). The inspector's `MessageTextField` registers itself while it's on screen and lets go on destroy; `release` only clears the target that's registered, so a text box leaving can't drop the one that replaced it. A click in the panel calls the field's own `insert`, the same `setRangeText` at the textarea's selection as its `+` buttons; a textarea keeps its selection after losing the focus, so the token lands where the cursor was. The panel's buttons cancel `mousedown` like the `+` buttons, so the focus stays in the text. With no text box on screen (nothing selected, a trigger or a condition) the buttons are disabled and the hint says to pick a message or a question first. `MessageTextField` injects the service as optional, so it still works without the builder page around it (as in the inspector specs before this slice).
- This is the decision from `/whats-next`: insert into the inspector's text box through a page-scoped service, rather than a panel that only shows the list.

### Slice 5: Parse (2026-12-10)

- **shared-events:** `ParseNode(id, position, source, kind, variable)`, `Kind` `NUMBER`, `EMAIL`, `YES_NO`, in `@JsonSubTypes` as `parse`. Outputs `found` and `notFound`. The rules are written on the record.
- **Rules (decided at `/whats-next`, refined while building):**
  - NUMBER: the first number; commas count as thousands only in groups of three ("1,200" → 1200, "4,5" → 4); a point is a decimal; a leading minus is kept. Stored without commas, so a Condition's "is more than" reads it.
  - EMAIL: the first address, without a full stop after it.
  - YES_NO: the first whole word in yes, y, yeah, yep, yup, sure, ok, okay → `yes`; no, n, nope, nah → `no`. The plan had "not" as a no-word; it's dropped, because "not sure" would be a no. A "not" before any of them makes the answer unclear instead, so it isn't found: without that, "not sure" would be a yes through "sure".
  - Not found keeps nothing, so a Parse that writes back to its own source leaves the answer as it was.
- **platform-service, `FlowChecker`:** a Parse needs an answer to read, a kind and a valid name (its own wording, "Name what it finds…"). Its name counts as kept. The value it reads must be kept by some step: `variableComparedBy` became `variableReadBy`, which covers a Condition's variable and a Parse's source.
- **flow-engine, `ParseStep`:** `find(node, text)` is static and pure, so its rules are unit-tested; `run` keeps what it found and returns the exit. A missing kind or name fails the run with the node's ID.
- **Frontend:**
  - `ParseNode`, `ParseKind`; `NODE_KINDS.parse` (a magnifier), last in the palette, whose note now says "Buttons and templates are hatching next." `PARSE_KINDS` holds each kind's label ("a number") and the rules the inspector lists, matching `ParseStep`.
  - Ports `found` and `notFound`; `portLabel` shows the second as "not found". Parse cards have room on the right for the longer labels.
  - `keptValues` counts a Parse as setting its name, so the panel says "Set by How many of you?, Parse".
  - `ParseCardBody`: "Finds a number in guests, kept as guests". `ParseInspector`: "Read the answer", "Look for" with its rules, "Keep what it finds as".
  - **`VariableNameField`** (new): the name input, the as-you-type check and the hint, now shared by Ask question, Set variable and Parse, as slice 4a planned for the third copy. The existing specs passed unchanged after the swap.
  - `namesWithCurrent` moved from `ConditionInspector` to `flow-graph.ts`, now that Parse's list needs it too.

### Close-out review (2026-12-10)

The principles review at `/feature-done` found no mechanical breaks (the hook passed on every file) and eight readability points. Seven are fixed; one was half-taken (see below). The names in the slice notes above are the ones used while building.

- **One word, "variable", in code.** The frontend mixed "kept value", "variable" and "answer" for one thing. Now: `FlowVariable`, `variablesOf(definition)`, `variableNames(definition)`; `VariablesPanel`'s input is `variables`; the Condition and Parse inspectors' lists are `variableChoices` / `noVariablesYet`. "Answer" stays in what people read ("Check the answer").
- **`flow-graph.ts` back to one job** (kinds, connections, geometry). The variable functions moved to `flow-variables.ts`, the Condition operators and Parse kinds with their labels and rules to `step-choices.ts`. `portLabel` stays, since it's about ports.
- **`FlowChecker` split:** reachability and the loop walk are `FlowPaths` (package-private, `check(nodesById, nextNodes, triggerId)`). `FlowChecker` keeps the graph, each step's settings and the variable rules (290 lines, was 338). Problems come out in the same order, and the tests didn't change.
- **No single-use interface:** `TextInsertion` takes a function, `InsertToken = (token) => void`, instead of an `InsertTarget` object.
- **`ConditionStep`:** `isMoreThan` and `isLessThan` return `false` for an answer with no number, instead of a `compare` that returned 0 as a sentinel.
- **`PublishedFlow`:** the engine's record of a stored version was `LiveFlow`, but a waiting run resumes on a version that may no longer be live. `LiveFlows.version` is `LiveFlows.published`. `LiveFlows` keeps its name: it's still where the live flows come from.
- **`FlowRunner`'s fields** are `sendMessageStep`, `conditionStep` and so on, so the `switch` reads `case ConditionNode condition -> conditionStep.run(condition, run)`.
- **Comments:** "Returns the output the run leaves by" is said once, in `FlowRunner`'s class comment, instead of on every step (Ask question keeps its "once the customer has answered"). `SendMessageInspector`'s comment only restated its name and is gone. Not taken: the review also flagged the Trigger and Send message card bodies' comments, but they say what the card shows ("shaped like the bubble the customer gets"), which the name doesn't.
- **Copy:** the empty notes in the Condition and Parse inspectors and the variables panel now all say a value comes from "an Ask question, a Set variable or a Parse". Parse's used to mention only Ask question.
- Also found while closing: `V3` made `waiting_node_id` `VARCHAR(255)`, not the plan's 64. Node IDs are short, so it was left as is.

## Problems faced

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

### 2026-12-10: Strict template checking was assumed off
**Problem:** slice 1's first notes said a wrong `[node]` binding inside a node `@case` would still compile, and were about to ask for a Stack config change.
**Why:** a wrong assumption about the project's Angular settings; it was never tried.
**What we did:** tried it on purpose: `[node]="42"` in `flow-node-card.html` fails `ng build` with TS2322. The file was restored and the note removed. A clean build now also proves each `@case`'s `@let` narrowing.

### 2026-12-10: The session broke off in the middle of slice 2
**Problem:** an API error, then the usage limit, cut the session off with the Ask question backend compiled but untested and nothing about it in this doc.
**Why:** a long session; the work wasn't checkpointed at the slice boundary.
**What we did:** the next session rebuilt the state from the code. 101 uncommitted files mixed 009's close-out, slice 1 and slice 2, and `FlowRunner` and `FlowChecker` held both slices' changes, so it became one checkpoint commit (`e0fd7f9`). The tests then passed first time (flow-engine 41, platform-service 58). Lesson: commit at each slice boundary.

### 2026-12-10: Docker Desktop not running for the backend tests, twice
**Problem:** slice 2's tests failed to reach the Docker API (`npipe:////./pipe/dockerDesktopLinuxEngine`); slice 5's verify failed with "Could not find a valid Docker environment" in `FlowApiTests` and `FlowPublishTests`.
**Why:** Docker Desktop had stopped between sessions; Testcontainers needs it.
**What we did:** started it (`Start-Process "C:\Program Files\Docker\Docker\Docker Desktop.exe"`), waited for `docker info`, and re-ran. Worth checking `docker info` before a long verify.

### 2026-12-10: Dropping "not" as a no-word made "not sure" a yes
**Problem:** the plan had "not" as a no-word for Parse's YES_NO. At `/whats-next` we dropped it because "not sure" would be a no, but writing `ParseStepTests` showed that "not sure" then became a yes through "sure".
**Why:** the first-word rule finds "sure" once "not" is skipped.
**What we did:** a "not" before a yes or no word makes the answer unclear, so Parse goes along not found (decisions.md, 2026-12-10). A "not sure" test in `ParseStepTests` covers it, and the plan's table was corrected.

### 2026-12-10: The plan's locking was more than needed
**Problem:** the plan and flow-engine.md expected a row lock to keep one contact's messages in order.
**Why:** the listener has a single consumer, so one engine already handles messages one at a time.
**What we did:** relied on that, with the partial unique index as the backstop for more consumers or instances. No test forces that race. flow-engine.md now says so.

## Bugs fixed

Log these as they happen, newest last. `/bugfix` adds them for you.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

### 2026-12-10: An answer's name was trimmed behind the user's back
**Symptom:** caught before it shipped: Ask question's inspector saved `variable.trim()` on every change, so the box and the stored name could differ, and a name with a space was quietly fixed instead of flagged.
**Cause:** trimming in the change handler.
**Fix:** the name is saved as typed; the as-you-type check flags a space, and Publish catches an empty name.
**Test:** `node-inspector.spec.ts`, "says how to fix an answer’s name as soon as it’s typed".

### 2026-12-10: A one-line check in a test expected exactly one problem
**Symptom:** `FlowCheckerTests.refusesALineFromAParsesNextOutput` failed: it expected one problem, the checker gave two.
**Cause:** the test, not the checker: a line from an output Parse doesn't have also leaves the message after it unreachable, which is reported too.
**Fix:** the test checks that the line problem is among them.
**Test:** the same test.

### 2026-12-11: a mistyped variable went out to the customer as typed
**Symptom:** on 011 slice 3's staging check, Bread Bot's message "{{bread}} it is, {{contact.name}}." passed publish. Robin got "{{bread}} it is, Robin Fields." although the run had kept `bread` = Rye. The variable had been typed by hand instead of with the "+ bread" button, which writes `{{vars.bread}}`.
**Cause:** `FlowChecker` only looked at `{{vars.…}}` in a step's text and never at any other `{{…}}`. The engine's `MessageText` leaves what it can't fill in as it is, by design (009), so nothing stood between the typo and the customer.
**Fix:** `checkPlaceholdersIn` looks at every `{{…}}` in the texts `textOf` gives (messages, questions, choices, template values, Set variable). Anything other than `{{contact.name}}`, `{{contact.phone}}` or `{{vars.…}}` is a problem. When what's inside is a valid variable name, the message suggests the `vars.` form; otherwise it lists what Hatch fills in. Bots already live aren't affected until their next publish.
**Test:** `FlowCheckerTests.refusesAKeptValueWrittenWithoutVars` (Bread Bot's text) and `refusesAPlaceholderHatchCannotFillIn` (`{{contact.email}}`). Both failed before the fix.
Checked on staging the same day: a new draft, **Typo Bot** ("typo" → "{{bread}} it is, {{contact.name}}."), was refused at publish. The step was marked red, with "{{bread}} would go out as typed. To use the kept value, write {{vars.bread}}." Typo Bot stays a draft on staging.

### 2026-12-13: a customer's WhatsApp name could pull a kept value into the bot's message
**Symptom:** found while writing the lifecycle and security reference, not seen on staging. A customer whose WhatsApp profile name is `{{vars.code}}` and who reaches "Hi {{contact.name}}!" would get "Hi 4821!", the value the run kept under `code`, instead of their own name. The customer chooses their name, so they could read any value their run had kept, a Webhook step's answer included.
**Cause:** `MessageText.render` filled in `{{contact.name}}` and `{{contact.phone}}` with plain replaces first, then ran the `{{vars.…}}` pattern over the result, so text that came from the name was read as placeholders the bot's author had typed.
**Fix:** one pattern for all three placeholders, filled in in one pass (`MessageText.valueOf`), so a filled-in value is never read again. Values still go through `Matcher.quoteReplacement`, now the name too.
**Test:** `MessageTextTests.neverFillsInAPlaceholderInTheContactsName` (failed before the fix with "Hi 4821!"), plus `neverFillsInAPlaceholderInAVariable` and `keepsDollarsAndBackslashesInTheContactsNameAsTyped` to guard the new pass. flow-engine's 133 tests pass.
Checked on staging the same day, through the simulator: a customer named `{{vars.how}}` (15550199313) sent "pickup" to Pickup Bot and got "Pick up or delivery, {{vars.how}}?". After a tap on Delivery, the bot replied "Delivery it is, {{vars.how}}. We'll bring it round." The run is `COMPLETED` with `how` = Delivery, so the name stayed as typed although the value was there to leak. Before the fix the reply would have been "Delivery it is, Delivery."

## Testing

- Slice 1: frontend 124 tests (009's 116 unchanged, apart from the renamed `edgePathsOf` and the `AUTOSAVE_DELAY_MS` import, plus 8 in `draft-autosave.spec.ts`: one quiet save for several changes, saved state, one save out at a time, `whenSaved` now and later, a failed save drops what waited, a resend after failure, `flush`). platform-service 50 and flow-engine 32 pass unchanged. By hand on staging: the builder (trigger, message and line panels, the tips, the cards), the Flows page, and the inbox's bot bubbles, delivered and failed. Not re-run by hand: a message through the simulator, since the engine only had renames and `BotAnswersTests` covers the run.
- Slice 2, backend: flow-engine 41, all passing (32 + 9 new).
  - `BotAnswersTests` (6): asks and waits on `q1`; carries on with the answer kept in `name`; two quick "hi"s are the question and its answer, in one run (the race from Risks); turned off while waiting, so the reply starts nothing and gets no answer; a question older than a day expires and "hi" starts a new run; a waiting run stays on version 1 after version 2 goes live.
  - `MessageTextTests` (3): fills variables, leaves an unkept one empty, keeps `$` and `\` as typed.
  - platform-service 58, all passing, including the new `FlowChecker` and API tests for questions, names, unkept values and loops.
- Slice 2, frontend: 133 tests, all passing (124 + 9 new).
  - `flow-graph.spec.ts` (4): a new question is empty; a question joins to the next step; `keptVariables` lists names once and sorted; it leaves out empty and invalid names.
  - `node-inspector.spec.ts` (5): a kept answer goes into a message; buttons come in order (customer, then answers); a question's text gets the same buttons; naming the answer; a wrong name is flagged as typed.
  - `ng build` is clean.
- **Slice 2 by hand on staging** (2026-12-10, Brave, with the simulator; times are UTC):
  - In the builder, a new bot "Name Bot" was set up as: trigger `name` → Ask question "What's your name?", kept as `name` → Send message "Nice to meet you, {{vars.name}}!".
    - Typing `first name` turned the field red with the rule; `name` cleared it.
    - Send message then offered `+ name`, which put `{{vars.name}}` at the cursor.
    - Publish took it as v1.
  - 17:47:40: the pretend phone (Robin Fields → Sunny Side Bakery) sent `name` and got "What's your name?". `Sam` got "Nice to meet you, Sam!" eight seconds later. Run `COMPLETED`, `{"name": "Sam"}`.
  - 17:47:57: two quick `name`s made one run, the question and "Nice to meet you, name!", as Risks expects. `{"name": "name"}`.
  - 17:48:07: `name` got the question, and the run was `WAITING`. 17:48:20: Turn off logged `Cancelled 1 waiting runs … up to version 1`. 17:48:23: `Sam` "starts no flow", and the phone got no answer. The run was `CANCELLED`.
  - The inbox showed the whole conversation, with every question and answer from the bot as a bot bubble with the bird.
  - Not checked by hand: expiry after 24 hours (`BotAnswersTests` covers it), and a waiting run staying on its version after a new one goes live (also covered there).

- Slice 3: platform-service 69 (58 + 11 `FlowCheckerTests`: passes with both ways out, refuses no answer, an answer nothing keeps, no operator, no value, a non-number for more/less than; passes a decimal, an emptiness check without a value, a no-line back to the question; refuses a loop through conditions only, and a `next` line from a condition). flow-engine 52 (41 + 8 `ConditionStepTests`: case and spaces, is not, contains, empty and only spaces, the first number, decimals and negatives, no number goes to neither, a non-number value fails; + 3 `BotAnswersTests` with the menu bot: yes gets the menu, "no thanks" gets "OK!" through the second condition, anything else asks again in the same run). Frontend 141 (133 + 3 in `flow-graph.spec.ts`: a new condition, yes and no join to different steps and `next` doesn't, the no anchor sits one port below the yes; + 5 in `node-inspector.spec.ts`: picking the answer, the operator and the value, no value field for "is empty", a gone answer stays on the list, the "add a question first" note). `ng build` clean.
- **Slice 3 by hand on staging** (2026-12-10, Brave, with the simulator; times are UTC):
  - In the builder, "Menu Bot": trigger → Ask question "Would you like the menu?", kept as `choice` → Condition "choice is yes" → yes: "Here's the menu." / no: Condition "choice contains no" → yes: "OK!" / no: back to the question. The cards showed YES and NO dots, one port apart, and every line started on its own dot.
  - Publish first refused the trigger: `menu` already starts Welcome Bot. The conditions passed. With the keyword `lunch` it went live as v1.
  - 18:01:55: `lunch` → the question; `Yes` → "Here's the menu." Run `COMPLETED`, `{"choice": "Yes"}`.
  - 18:02:09: `lunch` → the question; `maybe` → the question again; `no thanks` → "OK!". One run, `COMPLETED`, `{"choice": "no thanks"}`. No errors in the engine's log.
  - Menu Bot is still live on `lunch` in the staging workspace.

- Slice 4a (Set variable): platform-service 77 (69 + 8 `FlowCheckerTests`: a value a later message uses passes; no name, a name with a space, no value, a value over 1000, a value using a name nothing keeps are refused; a Condition on a set value passes; a loop through a Set variable alone is refused). flow-engine 54 (52 + 2 `BotAnswersTests`: "Hello {{contact.name}}" kept and sent as "Hello Sam!", stored as `{"greeting": "Hello Sam"}`; a Set variable after a question changes the answer, "Dr {{vars.name}}" → "Hello Dr Sam"). Frontend 147 (141 + 2 in `flow-graph.spec.ts`: a new Set variable, its names join `keptVariables`; + 4 in `node-inspector.spec.ts`: naming it, a wrong name flagged as typed, insert buttons in the value, the 1000 limit). `ng build` clean.
- **Slice 4a by hand on staging** (2026-12-10, Brave): in the builder, "Greeting Bot": trigger `greet` → Set variable `greeting` = "Hello {{contact.name}}" (typed, then the customer's-name button) → Send message, whose insert buttons offered `+ greeting`, "{{vars.greeting}}!". The card read "greeting = Hello {{contact.name}}". Publish took it as v1.
  - 18:31:42 and 18:31:47 UTC: `greet` from the pretend phone (Robin Fields) got "Hello Robin Fields!" both times. Both runs `COMPLETED`, `{"greeting": "Hello Robin Fields"}`. No errors in the engine's log.
  - Greeting Bot is still live on `greet` in the staging workspace.
  - The simulator asked for its Basic sign-in again in a new Brave window; Claude can't enter it, so the user signed in.

- Slice 4b (the variables panel): frontend 155 (147 + 1 in `flow-graph.spec.ts`: `keptValues` with its setters in order, invalid names left out; + 5 in the new `variables-panel.spec.ts`: customer's details then kept values with their setters, a long question cut short and an empty one named by its kind, buttons disabled with no text box, a click inserts without taking the focus, the empty note; + 2 in `node-inspector.spec.ts`: a value from the panel lands where the cursor was after the text lost the focus, and a step with no text lets the panel go). `ng build` clean. Backend unchanged. Deployed to staging; all parts UP.
- **Slice 4b by hand on staging** (2026-12-10, Brave): Menu Bot's panel listed the customer's name and number, then `choice` "Set by Would you like the menu?". With nothing selected the buttons were greyed out and the hint said to pick a message or a question; with "Here's the menu." selected it said "Click one to put it where the cursor is." Typing " You said: " at the end, clicking `choice` in the panel and typing "!" gave "Here's the menu. You said: {{vars.choice}}!", so the token went in at the cursor and the focus stayed in the text. The message was put back to "Here's the menu." afterwards (draft only; live v1 untouched).

- Slice 5 (Parse): platform-service 84 (77 + 7 `FlowCheckerTests`: the table bot passes; no answer to read, an answer nothing keeps, no kind, no name are refused; a Condition on what a Parse finds passes; a `next` line from a Parse is refused). flow-engine 66 (54 + 10 `ParseStepTests`: first number, thousands/decimals/negatives, a comma that isn't thousands, no number, first email without the full stop, no email without a domain, yes/no from the first word, whole words only, "not sure", a missing kind fails; + 2 `BotAnswersTests` with product.md's table bot: "we'll be 4 of us" → "Great, a table for 4! See you soon." with `{"guests": "4"}`; "lots" → "Sorry…" and the question again, then "12" → "For groups over 8, please call us."). Frontend 162 (155 + 3 in `flow-graph.spec.ts`, + 3 in `node-inspector.spec.ts`, + 1 in `variables-panel.spec.ts`). `ng build` clean.
  - The first backend run failed to start platform-service's integration tests: Docker Desktop had stopped ("Could not find a valid Docker environment"). Started it and re-ran. One new checker test also expected exactly one problem from a `next` line out of a Parse, but the message it led to is then unreachable too, which is right; the test now checks it `contains` the line problem.
- **Close-out** (after the review fixes): platform-service 84, flow-engine 66, frontend 162, all passing with no test logic changed (renamed imports and names only); `ng build` clean. The fixes were not redeployed to staging, since nothing visible changed except the empty notes' wording.
- **Checked only by hand:** the builder's look (port labels, the panel, card bodies) and every conversation through the simulator, per slice above. **Not checked by hand:** the 24-hour expiry and a waiting run staying on its version after a new one goes live (both in `BotAnswersTests`).
- **Slice 5 in the builder on staging** (2026-12-10, Brave): "Table Bot" (keyword `table`) built as product.md describes. The Parse card showed FOUND and NOT FOUND, one port apart, and "Finds a number in guests, kept as guests"; the inspector listed the number rules. Publish took it as v1 with no problems. From the simulator's phone: `table`, "we'll be 4 of us" → "Great, a table for 4! See you soon."; `table`, "lots" → "Sorry, I didn't catch a number." and the question again, "12" → "For groups over 8, please call us." Both runs `COMPLETED`, with `{"guests": "4"}` and `{"guests": "12"}`; no errors in flow-engine's log.

## Decisions

- [2026-12-10: Code says node and edge; people see step and line](../../decisions.md)
- [2026-12-10: A bot's variables belong to its run, not to the contact](../../decisions.md)
- [2026-12-10: Turning a bot off cancels its waiting runs; a new version doesn't](../../decisions.md)
- [2026-12-10: A flow may loop only through an Ask question](../../decisions.md)
- [2026-12-10: A waiting run takes the customer's next message, and a contact has one active run](../../decisions.md)
- [2026-12-10: Parse's rules: the first match wins, and "not" makes a yes/no unclear](../../decisions.md)
- [2026-12-10: The variables panel inserts into the open text box through a page-scoped service](../../decisions.md)

## Follow-ups

- **An escape word** ("STOP", "cancel") for a customer stuck in a question: still an open question in flow-engine.md.
- **Run history** (`/api/runs`): there's no way to see a run's variables or why it failed except the database.
- **Staging bots:** Name Bot (`name`), Menu Bot (`lunch`), Greeting Bot (`greet`) and Table Bot (`table`) are live in the staging workspace from the checks. Menu Bot's draft has an empty, unconnected Send message nobody added on purpose; its live v1 is fine.
- **Parse's rules in two places** (`ParseStep` and `PARSE_KINDS` in `step-choices.ts`): a test that compares them would need both stacks; for now a comment on each points to the other.
- `templates/templates-page.html` (007) still nests control flow three levels deep. Not part of this clean-up; flatten it when 007 or 008 next touches the page. Done in 007 slice 3 (`TemplateCard`).

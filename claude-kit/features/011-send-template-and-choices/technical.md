# 011 Send template and choices: technical

> **Status:** done · **Services:** shared-events, platform-service, flow-engine, whatsapp-connector, inbox-service, meta-simulator, frontend · **Started:** 2026-12-11 · **Done:** 2026-12-11
> Business side: [product.md](product.md)

## Summary

Three new flow steps. **Send template** sends an approved template with its variables rendered from the run (`{{contact.name}}`, `{{vars.x}}`), reusing 008's whole send path. **Buttons** (up to 3 reply buttons) and **List** (up to 10 rows) send WhatsApp interactive messages, then the run waits like an Ask question and leaves by the chosen choice's output, or by `other` when the customer types instead. Send template can do the same with a template's quick replies ("Wait for a tap"). 011 was planned as "WhatsApp actions" with Hand over to a human and Delay too; those two need their own plumbing (new events, a scheduler) and move to 012.

## Plan

### Approach

- **Send template** reuses `MessageSend.Template` from 008: the connector already checks the template (approved, in the number's account, the right number of non-blank values) and sends it, and the simulator already plays it. The engine only builds the event.
- **The engine doesn't know the templates.** The step stores what the builder picked: name, language, the header and body text as they were at pick time, and one value per variable. The checker counts variables from that copy; the engine fills the body copy in for the inbox's `text`. Whether the template is still approved is the connector's check at send time, as for the inbox (a refusal shows as a failed message in the chat).
  - Rejected: platform-service asking the connector at publish (REST between services for a check that can go stale a minute later anyway); the connector filling in the text (it would have to send `text` back to the inbox).
- **A value that renders empty fails the run** (`FlowRunFailedException`, "Template order_ready's {{1}} came out empty"), instead of sending something Meta refuses. `{{contact.name}}` already falls back to "there".
- **Choices wait like a question.** Buttons, List and Send template with "Wait for a tap" send, then save the run `WAITING` on that step (010's `waiting_node_id`, 24-hour expiry, one active run). The next message resumes it: a tap whose choice ID is one of the step's leaves by that choice's output; anything else (typed text, a tap on an older message) leaves by `other`. The chosen title, or the typed text, is kept under the step's optional variable.
- **Choice IDs are the step's**: `<node id>:<choice id>`, so a tap on another step's buttons never matches by accident. A template quick reply's ID is its button text, which is the payload Meta sends back when the business set none.
- **Interactive messages are free-form**, so they need the 24-hour window, which holds while a bot answers. The connector's window check covers them like text.
- Rejected: one generic "Choices" node with a style switch (Buttons and List have different limits and look different in the builder); typed text matching a button's title (a typo would pick the wrong path; `other` plus a Condition covers it).

### Changes per service

| Service | Change |
|---|---|
| shared-events | `SendTemplateNode`, `ButtonsNode`, `ListNode` in `FlowNode`. `MessageSend.Interactive` (buttons or list). `MessageReceived.choiceId`. |
| platform-service | `FlowChecker`: the three steps' rules (below), their outputs, `{{vars.x}}` in template values and choice text, a kept variable's name. |
| flow-engine | `SendTemplateStep`, `ButtonsStep`, `ListStep`; `OutgoingMessages` sends templates and interactive messages; resume picks the output by `choiceId`; `IncomingMessages` reads `interactive` too. |
| whatsapp-connector | Sends `interactive` (`MetaGraphClient.sendInteractive`). The webhook reads `interactive.button_reply` / `list_reply` (type `interactive`, text = title, `choiceId` = id) and a template tap's `button.payload` as `choiceId`. |
| inbox-service | A bot's template keeps its name and language (bubble header, footer and buttons as in 008). `V7__message_choices.sql`: the choices of an interactive message, for the bubble. |
| meta-simulator | Takes `interactive` (Meta's limits and error codes), shows buttons and lists on the phone, and sends `button_reply` / `list_reply` on a tap. |
| frontend | Three node kinds: palette, card bodies (one output per choice, plus `other`), inspectors (template picker with variable fields and the variables panel; choice editors with counts). The inbox bubble shows an interactive message's choices and labels a tapped choice. |

### Data

- **inbox-service:** `V7__message_choices.sql`: `messages.choices JSONB` (titles, and `list` or `buttons`), null for other messages.
- **flow-engine:** none: waiting reuses `waiting_node_id` and `waiting_since`.
- **platform-service:** none: the steps live in the definition's JSONB.

### Events and APIs

- `FlowDefinition` (platform-service → flow-engine in `flow.published`) gains three node types:
  - `sendTemplate`: `templateName`, `language`, `header` and `body` (the text as picked), `headerValues`, `bodyValues`, `waitForTap`, `quickReplies` (button texts, as picked), `variable`. Outputs: `next`; with `waitForTap`, one per quick reply plus `other`.
  - `buttons`: `text`, `choices` (`id`, `title`), `variable`. Outputs: one per choice, `other`.
  - `list`: `text`, `buttonLabel`, `choices` (`id`, `title`, `description`), `variable`. Outputs: one per choice, `other`.
- `message.send` gains `interactive` (`kind` `buttons` or `list`, `body`, `buttonLabel`, `choices`), type `interactive`; `template` from 008 is now also sent by the engine.
- `message.received` gains `choiceId`: the tapped choice's ID, or a template quick reply's payload; null for anything typed. Types `interactive` and `button` carry the choice's title as `text`.
- No new REST endpoints. The builder lists templates from 007's `/api/templates`.

### Checks at publish (`FlowChecker`)

- **Send template:** a template picked; as many non-blank values as the stored header and body have distinct `{{n}}`, each at most 1000 characters (Meta's limit is per message, this keeps one value sane); with `waitForTap`, at least one quick reply.
- **Buttons:** text 1–1024 characters; 1–3 choices; titles 1–20 characters and different from each other.
- **List:** text 1–1024; button label 1–20; 1–10 choices; titles 1–24 and different; descriptions at most 72.
- All three: `{{vars.x}}` kept somewhere in the flow; the variable name, if set, valid as in 010.

### Slices

Each slice runs end to end and can be shown on staging with the simulator.

1. [x] **Send template.** Done 2026-12-11, checked on staging. The node, its card and inspector (approved templates of the workspace, a field per variable with the variables panel, the 007 preview), the checks, `SendTemplateStep`, and the bot's template shown in full in the inbox. Check: a keyword bot sends `order_ready` with `{{contact.name}}` and a typed order number, and it arrives filled in on the phone.
2. [x] **Buttons.** Done 2026-12-11, checked on staging. `MessageSend.Interactive`, `MessageReceived.choiceId`, the connector both ways, the simulator's phone, `ButtonsStep` with waiting and resume by choice, the card with one output per button and `other`, the inbox bubble with its buttons. Check: "Pick up / Delivery" goes two ways on staging; typing "tomorrow" goes by `other`.
3. [x] **List.** Done 2026-12-11, checked on staging. The list shape on top of slice 2: inspector, card, simulator sheet, bubble. Check: a two-item list on staging, both picks and a typed reply. The ten-choice limit is covered by tests (checker, simulator), not by hand.
4. [x] **Wait for a template's tap.** Done 2026-12-11, checked on staging. Send template's "Wait for a tap": outputs per quick reply, resume by payload. Check: `order_ready`'s "Need more time" leads to its own message.

### Risks

- **Meta's interactive shapes and limits.** The simulator follows Meta's documented samples, as in 006; real Meta checks wait for the same sitting as 007's and 008's.
- **A card with eleven outputs** (a full list plus `other`) is tall; port spacing is fixed at 30 px (`flow-graph.ts`), so it fits but the canvas needs a check.
- **The copied template text can drift** if a template is edited and approved again on Meta; the inbox would show the old body. The builder can flag a step whose copy no longer matches the synced template (later, if it happens).
- **A tap after the run moved on** (the customer taps an old button) goes by `other` of whatever waits now, or starts nothing. Accepted; the inbox still shows it.

## Implementation notes

**Where it differs from the plan:**

- Hand over to a human and Delay moved to 012 before any code (decisions.md, 2026-12-11).
- `ButtonsStep` and the planned `ListStep` are one `ChoicesStep`: they differ only in the interactive kind and the list's button label (slice 3).
- One `Choice` record with an optional `description` serves both Buttons and List, instead of a second record for rows (slice 3).
- A waiting Send template's outputs are named by the quick reply's text, not an ID. Meta sends the text back as the payload, so nothing has to map between them (slice 4).
- The inbox labels any tapped button or list choice "↩ Tapped a choice", since it can't tell them apart; a template's quick reply stays "↩ Quick reply".
- Not planned: `withDefaults` in the builder and defaulted fields in `SendTemplateNode`, after slice 4 broke opening older bots (Bugs fixed).

### Slice 1: Send template (2026-12-11)

- **shared-events:** `SendTemplateNode(id, position, templateName, language, header, body, headerValues, bodyValues)`, type `sendTemplate`; null value lists become empty. The waiting fields (`waitForTap`, `quickReplies`, `variable`) come with slice 4.
- **platform-service:** `FlowChecker.checkTemplate`: a template picked (name, language and body), then for header and body as many non-blank values as the copied text has distinct `{{n}}` (`TEMPLATE_VARIABLE`, counted like the connector), none longer than 1000, and no more values than blanks. `{{vars.x}}` in the values is checked like a message's text (`textOf` joins them).
- **flow-engine:** `SendTemplateStep` renders each value with `MessageText`, squeezes line breaks, tabs and runs of spaces to one space (Meta refuses them in a value, #132018, and an answer can have them), fails the run if one comes out empty, and fills the copied body in for the chat. `OutgoingMessages.sendTemplate` publishes `message.send` type `template` with `MessageSend.Template`; text and template share one `publish`.
- **inbox-service:** `Message.fromBot` keeps the template's name and language, so 008's bubble shows a bot's template in full (header, footer, buttons) like an agent's.
- **frontend:**
  - `SendTemplateNode` in `flow.models.ts`; the kind, its palette place (after Send message), port and new node in `flow-graph.ts`.
  - `SendTemplateCardBody`: the template's name and language as a chip, and its body with the values as set (an empty one shows `{{n}}`).
  - `SendTemplateInspector`: a select of the workspace's approved templates without media headers (007's `/api/templates`), the 007 `TemplatePreview` with the values, and a `MessageTextField` per blank (two rows, at most 1000, Meta's example as the placeholder). Picking copies the header (only a text header) and body and resets the values. A warning when the picked template is no longer approved or synced.
  - `MessageTextField` takes `rows`, and a field takes the variables panel's insertions when focused, not only when it appears: with several fields, the panel inserts into the one you were in.

### Slice 2: Buttons (2026-12-11)

- **shared-events:** `ButtonsNode(id, position, text, choices, variable)` with `Choice(id, title)` and the `OTHER` port name, type `buttons`. `MessageSend.Interactive(kind, buttonLabel, choices)` with `Choice(id, title, description)`, so slice 3's list fits the same record. `MessageReceived.choiceId` as the last field; every existing constructor call got `null`.
- **whatsapp-connector:**
  - `MetaInteractiveMessage.of(interactive, text)` builds Meta's `interactive` object: `button` with reply buttons, or `list` with one section of rows (ready for slice 3).
  - `MetaGraphClient.sendInteractive`. `OutgoingMessageService` sends it ahead of the text path, so the window check (`template == null`) still applies to buttons.
  - The webhook reads `interactive.button_reply` / `list_reply`: the title as `text`, the ID as `choiceId`. A template quick reply's `button.payload` is now its `choiceId` too.
- **meta-simulator:** takes `type: interactive` with Meta's limits (1–3 buttons, title up to 20, body up to 1024, ID required) and Meta's wording. A message keeps its `replyButtons` (id, title) next to `quickReplies`. The page's tap endpoint stays one: `ChatMessage.tapOf` finds the button by its text, and a reply button's tap goes out as `interactive` / `button_reply` with its ID. Meta requires different titles, so the title is enough to find it. The phone shows both kinds of buttons the same way.
- **flow-engine:**
  - `ButtonsStep` sends the rendered text with a button per choice, IDs `<step id>:<choice id>`, then waits.
  - `FlowRunner.resume` now looks up any waiting step (`PublishedFlow.waitingStep`). An Ask question keeps the answer and leaves by `next`. Buttons keep the title or typed text when they have a variable, and leave by `ButtonsStep.exitFor`: the choice whose full ID matches `choiceId`, else `other`.
  - `FlowRun.resumed()` split out of `answered`. `IncomingMessages` reads `interactive` too.
- **platform-service:**
  - `FlowChecker` gives Buttons an output per choice ID plus `other`.
  - Its checks: text 1–1024, 1–3 buttons, titles 1–20 and different (case and spaces around ignored), IDs `[A-Za-z0-9_-]{1,40}` and not `other`. The variable is optional, and checked only when set.
  - `FlowPaths` counts Buttons as waiting, so a loop back through them is fine.
- **inbox-service:** `V7__message_choices.sql` (`messages.choices JSONB`, the button titles). `Message.fromBot` keeps them, and `MessageDto.choices` hands them to the chat. For slice 3's list we'll add what the list needs then: not designed ahead.
- **frontend:**
  - Inbox: `InboxMessage.choices`. The bubble shows a bot's choices as its buttons, and labels a customer's `interactive` message "↩ Tapped a button" (`button` stays "↩ Quick reply").
  - Builder:
    - `ButtonsNode` and `Choice` models.
    - The `buttons` kind, after Ask question in the palette.
    - `outputPorts` is the choice IDs plus `other` for Buttons, and `portLabelOf` names a button's port by its title.
    - `replaceNode` drops lines from ports a step no longer has, so removing a button takes its line with it.
    - `ButtonsCardBody`: the bubble and the buttons.
    - `ButtonsInspector`: message (four rows, at most 1024), a title box per button with a 20-character limit and counter, add up to three, remove down to one, and an optional "Keep the tapped button as".
    - `flow-variables.ts` finds value-keeping steps with a type guard (`KeepingStep`), so Buttons with a variable show in the panel as "Set by Buttons".
  - The palette's footer now says "Lists are hatching next."

### Slice 3: List (2026-12-11)

- **shared-events:** `ListNode(id, position, text, buttonLabel, choices, variable)`, type `list`. `Choice` gains `description` (null on a button) instead of a second record for rows, so both steps share the engine's and checker's choice code. `OTHER` moved from `ButtonsNode` to `Choice`, since both steps leave by it.
- **flow-engine:** `ButtonsStep` became `ChoicesStep`: `runButtons` and `runList` differ only in the interactive kind and the list's button label. `exitFor(nodeId, choices, answer)` works for both. `FlowRunner.answer` is a switch over the waiting step: Ask question, Buttons, List.
- **platform-service:**
  - `checkChoices` and `checkChoice` take the noun ("button" or "choice") and the title limit, so the messages read right for each step.
  - List's own checks: text 1–1024, button label 1–20, 1–10 choices, titles up to 24, descriptions up to 72 (checked on any choice). `FlowPaths` counts List as waiting.
- **whatsapp-connector:** no code change. Slice 2 already built the `list` message (one section, a row's empty description left out) and reads `list_reply`. Tests cover both now.
- **meta-simulator:**
  - Takes `type: list` with Meta's limits: button label up to 20, 1–10 rows across sections, row title up to 24, description up to 72, ID required.
  - `ReplyButton` became `MessageChoice(id, title, description)`. `ChatMessage` has `choices` and `listButton`, and a tap carries `replyType` (`button_reply` or `list_reply`) for the webhook.
  - The page redraws the thread on every poll, so a list can't stay open behind its button. It shows "☰ <label>" with the rows under it, each with its description.
- **inbox-service:** no change. The bubble shows a list's choice titles like buttons. The tap label is now "↩ Tapped a choice", since the inbox can't tell a button from a list row.
- **frontend:**
  - `ListNode` and `ListChoice` (a `Choice` with `description`). The `list` kind comes after Buttons in the palette, and its ports and port labels work like Buttons'.
  - `ListCardBody`: the bubble, "☰ label" and the choice titles. It shares Buttons' card styles.
  - `ListInspector`: message, the list's button label (20), and per choice a title (24) and an optional description (72). Up to ten choices, down to one, plus an optional "Keep the picked choice as".
  - The palette footer now says "Hand over and Delay are hatching next."

### Slice 4: Wait for a template's tap (2026-12-11)

- **shared-events:** `SendTemplateNode` gains `waitForTap`, `quickReplies` (the template's quick-reply texts, copied when picked) and `variable`. A node from before has `false`, `[]` and null.
- **Outputs are named by the quick reply's text**, not by an ID like Buttons' choices. Meta sends the button's text back as the tap's payload when the business set none, so the port name and the tap match with nothing in between. Picking another template drops lines from replies it doesn't have (`replaceNode`, slice 2). The checker refuses a quick reply called "other", which would collide with the other port.
- **flow-engine:** `SendTemplateStep` waits after sending when `waitForTap`. `exitFor` leaves by the payload when the message is a `button` tap on one of the step's replies, and by `other` otherwise. `FlowRunner.chose` now takes the port, so Buttons, List and Send template share it.
  - A tap on an older template with the same reply text also matches. Accepted, as in Risks. A quick reply's payload carries no step ID.
- **platform-service:** waiting outputs, "no quick replies to wait for", and the variable name. `FlowPaths` counts a waiting Send template as a stop.
- **whatsapp-connector, meta-simulator, inbox-service:** no change. Slices 1 and 2 already carry a template tap as type `button` with its payload as `choiceId`.
- **frontend:**
  - Picking a template copies its QUICK_REPLY buttons' texts. "Wait for a tap" shows only when there are some, and adds "Keep the tapped reply as". Turning it off clears the name.
  - The card says "↩ Waits for a tap" and gets the same room for port labels as Buttons, through a `data-waits` attribute.
  - Drafts are stored as raw JSON, so a draft from slice 1 lacks the new fields. `withDefaults` fills them in when the builder loads a draft. An old step only offers waiting once its template is picked again, since its quick replies weren't copied then.

## Problems faced

### 2026-12-11: OneDrive locked a file mid-edit
**Problem:** a node script editing inbox-service's `Message.java` failed with `UNKNOWN: unknown error, open` while the Maven tests ran in the background.
**Why:** the repo lives in OneDrive. Its sync client holds a short lock on a file it's uploading, and Windows refuses to open the file for writing then. The edit script applies every change in memory and writes once, so nothing was half-written.
**What we did:** ran the same script again with a retry around the write (ten tries, half a second apart); it went through. Worth knowing: a write can fail here for no reason in the code. Retrying is safe because the scripts write each file in one go.

### 2026-12-11: 32 test errors with Docker Desktop off
**Problem:** the first test run of slice 3 had 32 errors in platform-service, all "Could not find a valid Docker environment".
**Why:** Docker Desktop wasn't running, so Testcontainers had nothing to start Postgres and RabbitMQ in.
**What we did:** started Docker Desktop and ran the tests again; all passed. Read the cause before the count: a wall of errors in one module at once is usually the environment, not the code.

### 2026-12-11: two uploads to staging cut off mid-stream
**Problem:** the first `node infra/deploy.mjs` died with "Connection reset by 62.83.135.66 port 22" and an EPIPE. Then the simulator's copy (`tar … | ssh … tar xzf -`) failed on the server with "gzip: unexpected end of file".
**Why:** the SSH connection dropped while sending. The server was fine (it answered straight away, 76 GB free), so it was the network. Piping tar straight into ssh has no retry. Worse, the remote command had already removed the old code folder before it found out the archive was short.
**What we did:** ran the deploy again, which worked. For the simulator, built the archive locally first, checked it with `tar tzf`, copied it with `scp`, then unpacked it and ran `start.sh`. The running simulator container was never touched, since it runs from its built image. Next time, copy first and replace the code only once the copy is whole.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

## Bugs fixed

### 2026-12-11: bots saved before slice 4 wouldn't open
**Symptom:** after slice 4's first deploy, opening Order Bot on staging showed "This bot isn't here". `GET /api/flows/{id}` returned 500, and platform-service logged "Cannot map `null` into type `boolean`".
**Cause:** `SendTemplateNode.waitForTap` was a primitive `boolean`. Order Bot's draft and published version were saved before the field existed. Jackson 3 refuses a missing primitive creator property (`FAIL_ON_NULL_FOR_PRIMITIVES` is on by default), unlike Jackson 2. The new tests all built nodes with the field, so none caught it. The engine reads published versions the same way and would have failed on Order Bot's next run.
**Fix:** `waitForTap` is a `Boolean`, and the record's constructor turns a missing one into `false`, the same way the lists default to empty. Lesson: a new field on a stored record is either an object type with a default, or needs a migration.
**Test:** `FlowApiTests.opensASendTemplateSavedBeforeItCouldWaitForATap` saves and opens a Send template in the old shape. It failed with 400 before the fix.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

## Testing

- **Slice 1:** platform-service 89 (+5 in `FlowCheckerTests`: every blank filled passes, nothing picked, a blank left empty, more values than blanks, a value using an answer no step keeps). flow-engine 69 (+2 in `BotAnswersTests`: a template filled in from the contact and a kept answer with its line break squeezed, a value that comes out empty fails the run and sends nothing). inbox-service 47 (+1 in `BotMessageTests`: a bot's template keeps its name and language). Frontend 197 (+4 `send-template-inspector.spec.ts`: only approved templates without media, picking copies the text with blank values, a field per blank with the example, the warning). `ng build` clean; the principles checker found nothing in 174 files.
- **Slice 1 by hand on staging** (2026-12-11, Brave, simulator number; the user signed in to Hatch and the simulator again after the deploy):
  - Built **Order Bot** in the builder: trigger "ready" → Ask question "What's your order number?" kept as `order` → Send template. The palette shows Send template after Send message. Its inspector listed the approved templates; `order_ready · en_US` showed the preview with both quick replies and a field per blank with "e.g. Robin" and "e.g. #1042". The insert buttons went into the blank last clicked (the second, after the first was filled). The card read "Hi {{contact.name}}, your order {{vars.order}} is ready…". Published as v1 with the celebration.
  - On the simulator's phone as Robin Fields: "ready" → the question → "#3001" → the template, read on the phone as "Your order is ready / Hi Robin Fields, your order #3001 is ready for pickup at Sunny Side Bakery. See you soon! / Reply STOP…" with "On my way" and "Need more time".
  - In Hatch, Robin's chat showed the bot's template in full (bold header, footer, both buttons) with the bird, "Bot" and read ticks. In the databases: the run COMPLETED with `{"order": "#3001"}`, and the message `template`, BOT, `order_ready` en_US, READ. No warnings or errors in the connector or engine.
  - Seen in passing: the palette's footer still said "Buttons and templates are hatching next". Now "Buttons and lists…", in the next deploy.
- **Slice 2 by hand on staging** (2026-12-11, Brave, simulator number). Hatch deployed, then the simulator rebuilt on the server; the user reconnected Sunny Side Bakery and signed in to the simulator.
  - Built **Pickup Bot**: trigger "pickup" → Buttons "Pick up or delivery, {{contact.name}}?" with Pick up and Delivery, kept as `how` → one Send message per button and one for other ("Please tap one of the buttons."). New Buttons came with one untitled button and an "other" port. Each title became its port's label as it was typed, and "+ how" appeared among the insert buttons. Published as v1.
  - On the phone as Robin Fields: "pickup" → the question with two buttons → tapped Delivery → "Delivery it is, Robin Fields. We'll bring it round." Then "pickup" again and typed "tomorrow" → "Please tap one of the buttons."
  - In Hatch, the chat showed the bot's buttons under its bubbles and "↩ Tapped a button" over Delivery. In the databases: both runs COMPLETED, with `how` = "Delivery" and "tomorrow" (a typed reply is kept too, as planned). The inbox stored the bot's message as `interactive` with `["Pick up", "Delivery"]` and the tap as an incoming `interactive`, all READ. No warnings or errors in the connector, engine or inbox.
  - Found: the 112 px the card kept for port labels squeezed the message into a narrow column, breaking "{{contact.name}}" mid-word. Now 92 px, as on Parse, with labels cut at 76 px with an ellipsis. Deployed, and after signing in again, Pickup Bot's card shows "{{contact.name}}" whole, with only the "?" on the next line. The bubble is still narrower than on other cards, the price of keeping the labels inside the card. A title long enough to be cut short wasn't tried on staging, to leave the live bot's draft untouched.

- **Slice 2:** platform-service 96 (+7 in `FlowCheckerTests`: buttons with a path for each and other pass; a line from a button the step doesn't have, more than three buttons, a title over 20, two buttons with the same title, buttons without text, and a loop from buttons that never comes back to them are refused). whatsapp-connector 76 (+4: buttons go out as Meta's interactive message; buttons to a closed window are refused; a tapped reply button is passed on with its title and ID; a typed message has no choice). flow-engine 73 (+4 in `BotAnswersTests`: sends buttons and waits; leaves by the tapped one's output; by other when the customer types; by other when the tap is on another step's button). inbox-service 48 (+1 in `BotMessageTests`: the bot's buttons show under its message). meta-simulator 47 (+2, including reply buttons with a title over 20 refused). Frontend 207 (+10, `buttons-inspector.spec.ts` among them). The totals are from that day's runs.
- **Slice 3:** platform-service 101 (+5 in `FlowCheckerTests`: a list with a path per choice and other passes; more than ten choices, a title over 24, a description over 72, and a missing list button are refused). flow-engine 75 (+2 in `BotAnswersTests`: a list goes out with its button label and descriptions, a pick leaves by its choice's output). whatsapp-connector 78 (+2: a list goes out as Meta's `list` with one section and no empty description; a `list_reply` comes in with its title and ID). meta-simulator 49 (+2: a picked row goes to Hatch as `list_reply`; more than ten rows are refused with Meta's wording). inbox-service 48 (no change). Frontend 213 (+6: `list-inspector.spec.ts` ×4, `flow-graph.spec` ×2). `ng build` clean; the principles checker found nothing in 143 files.
- **Slice 3 by hand on staging** (2026-12-11, Chrome, simulator number). Hatch deployed, then the simulator rebuilt; the user reconnected Sunny Side Bakery and signed in to the simulator.
  - Built **Bread Bot**: trigger "bread" → List "Hi {{contact.name}}, which bread would you like?", button "See the breads", Sourdough ("Our house loaf, baked daily") and Rye, kept as `bread` → Sourdough and Rye to one Send message, other to "Please pick a bread from the list." List sits after Buttons in the palette. New List came with one untitled choice and an "other" port, and the card showed "☰ See the breads" with the choices. Sourdough's port label is cut to "SOURDOU…", as planned. Published as v1.
  - On the phone as Robin Fields: "bread" → the message with "☰ See the breads", Sourdough with its description, and Rye. Tapped Rye → "{{bread}} it is, Robin Fields…". The bot had taken the right path and kept `{"bread": "Rye"}`, but the message said `{{bread}}` literally. I had typed the variable by hand instead of using the "+ bread" insert button, which writes `{{vars.bread}}`. The engine leaves an unknown `{{…}}` alone, as designed. Fixed the text with the insert button and published v2.
  - Then "bread" → tapped Sourdough → "Sourdough it is, Robin Fields. We'll have it ready at 9." Then "bread" → typed "whatever is fresh" → "Please pick a bread from the list."
  - In Hatch, the chat showed the list's choices under the bot's bubbles and "↩ Tapped a choice" over Sourdough. In the databases: the three runs COMPLETED with `bread` = Rye, Sourdough and "whatever is fresh". The inbox stored the list as `interactive` with `["Sourdough", "Rye"]`, all READ. No warnings or errors in the connector, engine, inbox or platform.

- **Slice 4:**
  - platform-service 105: +3 in `FlowCheckerTests` (a waiting template with a path per reply and other passes; no quick replies to wait for; a line from next once it waits), and +1 in `FlowApiTests` (a Send template saved before slice 4 opens; see Bugs fixed).
  - flow-engine 78: +3 in `BotAnswersTests` (sends and waits, a tapped quick reply leaves by its output and is kept, typed text goes by other).
  - Frontend 218: +5 (`send-template-inspector.spec` ×3: copies only quick replies, offers waiting only with them, drops the name when it stops waiting; `flow-graph.spec` ×2: outputs, `withDefaults`).
  - The connector, inbox and simulator compile; their code didn't change. `ng build` clean; the principles checker found nothing.
- **Slice 4 by hand on staging** (2026-12-11, Chrome, simulator number; the simulator wasn't restarted, so Sunny Side stayed subscribed; the user signed in to the simulator again in a new tab).
  - The first deploy broke opening Order Bot (Bugs fixed). After the fix and a second deploy it opened as before.
  - Built **Collect Bot**: trigger "collect" → Send template `order_ready` with `{{contact.name}}` and "#3002", "Wait for a tap" on, kept as `reply` → "On my way" to "See you soon, {{contact.name}}!", "Need more time" to "No rush, we'll keep it until 6.", other to "Tap a button under the message, please.". "Wait for a tap" appeared under the blanks once the template was picked. Turning it on gave the card ON MY WAY, NEED MOR… and OTHER outputs and "↩ Waits for a tap". "+ reply" joined the insert buttons. Published as v1.
  - On the phone as Robin Fields, three rounds: tapped Need more time → "No rush, we'll keep it until 6."; typed "can I come at 7?" → "Tap a button under the message, please."; tapped On my way → "See you soon, Robin Fields!".
  - In the databases: the three runs COMPLETED with `reply` = "Need more time", "can I come at 7?" and "On my way", none left waiting. The inbox stored the template (READ), the tap as an incoming `button`, and the replies (READ). No warnings or errors in the connector, engine, inbox or platform. The inbox screen wasn't opened this time; slices 1 and 2 already showed a bot's template and a tapped quick reply there.
  - Seen: the room the card keeps for output labels squeezes the template's text into a narrow column, as on Buttons.
- **Close-out** (2026-12-11, `/feature-done`):
  - All tests: platform-service 107, whatsapp-connector 78, flow-engine 78, inbox-service 48, meta-simulator 49, gateway 21, frontend 222. `ng build` clean. The principles checker found nothing in the 70 files 011 touched.
  - The `principles-reviewer` agent found 6 must-fix items and about 35 to consider. Fixed:
    - **Same words:** `ChoicesStep.send`'s `template` parameter is now `text`. The Send template inspector's `choices` / `noChoices` are now `approvedTemplates` / `noApprovedTemplates`. The simulator's tap path, which now serves every kind of button, is no longer called "quick reply": `QuickReplyTap` → `Tap`, `/sim/api/quick-replies` → `/sim/api/taps`, and the page's functions and CSS classes → `choiceButtonsOf`, `choiceButton`, `tapChoice`, `.choice-buttons`, `.choice-button`.
    - **One thing per test:** the "adds … up to three/ten", "removes, but never the last one" and "offers to wait only with quick replies" specs are now two tests each.
    - **Comments and copy that were wrong:** `FlowRunner`, `FlowRun`, `IncomingMessages` and `FlowPaths` said only an Ask question waits. `Message` and `MessageDto` said text is null for anything but text. Two comments were broken mid-sentence. `OUTPUT_PORTS` didn't mention a waiting Send template. The empty states of the variables panel, Condition and Parse listed only Ask question, Set variable and Parse as steps that keep an answer. `FlowNodeCard.waitsForTap` now reads `waitForTap` instead of counting ports.
  - Left as they are, with reasons:
    - Splitting `FlowChecker` (about 450 lines), switching `OutgoingMessageService` on `type`, one `postMessage` in `MetaGraphClient`, and grouping `ChatMessage`'s 15 fields: worth doing, but each reshapes code from 005, 008, 009 or 010 too. A refactor of its own, not part of closing 011.
    - `MessageSend.Interactive.kind` as an enum: the event's `type` is a string as well, and they travel together. Changing one means changing both, and every listener.
    - Matching a tap by type in `ChoicesStep.exitFor`, as `SendTemplateStep.exitFor` does: the step-scoped ID already makes a match impossible for anything but a tap on that step. The template needs the type because its reply has no ID.
    - The smaller readability points (shared SCSS names, `setChoice` vs `setTitle`, the 1024 limit named twice, `isBlank` used everywhere, the repeated name message, test helpers): left for when those files are next touched.
  - Not deployed: the review's changes are names, comments, tests and three empty-state lines. Hatch goes out with the next deploy. The simulator's renamed endpoint goes out with the next simulator update, which needs the number reconnected.

## Decisions

- [Hand over to a human and Delay move from 011 to their own feature (012)](../../decisions.md)
- [A Send template step keeps a copy of its template; the engine never looks templates up](../../decisions.md)
- [A tap matches its step by ID; typed text never matches a choice](../../decisions.md)
- [A field added to a flow step has a default in its record](../../decisions.md)

All four dated 2026-12-11.

## Follow-ups

- **Real Meta:** buttons, lists and quick-reply taps were only checked against the simulator. Check them on a real number in the same sitting as 007's and 008's real-Meta checks.
- **The card squeezes the message** when it keeps room for output labels (Buttons, List, a waiting Send template). A wider card for these steps, or labels outside it, would fix it; it needs `NODE_WIDTH` and the line geometry changed together.
- **A copied template can drift** from the synced one if the business edits it on Meta. The builder could flag a Send template whose copy no longer matches (Risks).
- **An older Send template step** (from before slice 4) only offers "Wait for a tap" after its template is picked again, since its quick replies weren't copied.
- **Fun part, not built:** a "First buttons bot" badge, and the bird in the new steps' empty states (product.md).
- A choice title long enough to be cut on its port label was only checked by tests, not by hand, to leave the live bots' drafts alone.
- **Typo Bot** is a throwaway draft on staging from the variable-check fix; delete it whenever.

- ~~A message with a mistyped variable (`{{bread}}` instead of `{{vars.bread}}`) passes the checker and goes out as typed.~~ Fixed 2026-12-11, logged under 010's Bugs fixed.

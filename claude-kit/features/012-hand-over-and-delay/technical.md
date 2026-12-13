# 012 Hand over and Delay: technical

> **Status:** done · **Services:** shared-events, platform-service, flow-engine, inbox-service, frontend (and the gateway, for 002's bug found on the way) · **Started:** 2026-12-11 · **Done:** 2026-12-12
> Business side: [product.md](product.md)

## Summary

The two steps split off from 011 (decisions.md, 2026-12-11).

- **Hand over** ends the run, pauses bots for that customer on that number, and tells the inbox.
- The inbox marks the chat as the team's. It lets an agent **take over** any chat, which happens automatically on a reply, and **hand back** to the bot. Both are events the engine follows.
- **Delay** parks a run with a wake-up time. A scheduled job in the engine picks it up when it's due and carries on from the Delay's `next`.

No new service or dependency. Spring's own `@Scheduled` runs the Delay job.

## Plan

### Approach

**Who knows that a person has the chat.** The inbox owns the conversation and shows its state. The engine must decide on every message whether bots may answer, and services don't read each other's data. So the engine keeps its own small record per number and contact, `paused_conversations`, fed by events:

- The **engine pauses the chat itself** when a run reaches Hand over, in the same transaction, then publishes `conversation.handed_over`. The customer's next message may arrive before the inbox has heard anything, and the bot must already be quiet.
- The **inbox** publishes `conversation.taken_over` when an agent takes a chat (by the button, or by replying while bots are on), and `conversation.handed_back` when the agent gives it back. The engine pauses or unpauses on them.
- While a chat is paused, `IncomingMessages` records the message as handled and starts or resumes nothing. The inbox still shows it.
- **Taking over cancels the contact's active run** on that number, waiting or delayed. After a hand back, the bot starts fresh on the next message instead of answering a question it asked an hour ago.
- **Order:** takeover and hand back come on separate queues, so a hand back can overtake its takeover. Each `paused_conversations` row keeps the `occurredAt` of the event that last set it, and an older event changes nothing. The row is never deleted: hand back sets `paused = false`.
- Rejected:
  - The engine asking the inbox over REST on every message: a call per message, and bots stop when the inbox is down.
  - The inbox deciding alone and dropping messages before the engine: the engine gets `message.received` straight from the connector, not through the inbox.
  - Pausing only once the inbox replies to a handover: a race in which the bot answers in between.

**Replying takes over.** An agent's reply or template send in a chat the bots have marks it the team's and publishes `conversation.taken_over`, in the reply's own transaction. This stops a bot and a person talking over each other (inbox-service.md, Key rules).

**Hand back is manual.** No automatic release after a quiet period yet. It stays an open question in inbox-service.md and a follow-up, since it needs a timer in the inbox.

**Delay parks the run.** `DelayStep` saves the run `WAITING` on the Delay with `wake_at = now + delay` and stops the walk.

- `DueRuns`, a `@Scheduled` job every 15 seconds, finds runs whose `wake_at` has passed. It works across workspaces, so it uses a native `...AcrossWorkspaces` query, as decisions.md, 2026-12-05 allows, with `FOR UPDATE SKIP LOCKED` so a second instance couldn't take the same run.
- It resumes each run inside `WorkspaceScope` and its own transaction, from the Delay's `next`.
- A message during a delay is handled like a message to a paused chat: it's recorded, the run sleeps on, and no other bot starts (one active run per contact, 010). Treating it as the run's answer would make Delay a second Ask question.
- Up to 24 hours (1 minute minimum), so the run never outlives the window it was started in by more than a day. The run's own sends after the delay still need the customer's 24-hour window. A text sent after the window has closed fails in the connector as today. A Send template works regardless.
- **Context for the steps after a delay:** the steps take the incoming `MessageReceived` for the workspace, number, contact, name and the `wamid` that seeds message IDs. A woken run has no message. The run stores `contact_name` (V4), and waking builds the context from the run, with `wake:<run id>:<delay step id>` instead of a `wamid`. The derived message IDs stay stable when a wake is retried. The exact shape (a synthetic `MessageReceived`, or a small record the steps take instead) is decided in slice 3, as the smallest change that keeps `FlowRunner` readable.
- **Loops:** a Delay doesn't count as waiting for the customer (`FlowPaths`). A loop through only a Delay would message the customer forever, an hour apart.
- Rejected:
  - RabbitMQ delayed messages: needs a plugin on the broker (new infra), or a TTL and dead-letter queue per delay length.
  - A timer in memory: lost on restart.
  - Quartz: a new dependency for one query every 15 seconds.

### Changes per service

| Service | Change |
|---|---|
| shared-events | `HandOverNode(id, position, note)` (no outputs) and `DelayNode(id, position, amount, unit)` (`MINUTES` or `HOURS`; output `next`). `ConversationHandedOver`, `ConversationTakenOver`, `ConversationHandedBack`. |
| platform-service | `FlowChecker`: Hand over's note at most 500 characters, `{{…}}` checked like any text, no outputs. Delay from 1 minute to 24 hours, a whole number. `FlowPaths` doesn't count Delay as waiting. |
| flow-engine | `HandOverStep` (pause, publish, end the run `COMPLETED`). `PausedConversations` and its listeners. `IncomingMessages` skips paused chats and delayed runs. `DelayStep`, `DueRuns` (`@EnableScheduling`), and waking a run. |
| inbox-service | `conversations` gains who has the chat and the handover's note and bot. The `conversation.handed_over` listener. `POST /api/conversations/{id}/take-over` and `/hand-back`. A reply or template send takes over. `ConversationDto` carries the state. |
| frontend | Palette: Hand over and Delay, with their cards and inspectors; the "hatching next" footer goes. Inbox: a mark in the chat list, the "Handed to your team" banner with the note, Take over and Hand back to the bot. |
| whatsapp-connector, meta-simulator | No change. |

### Data

- **flow-engine `V4`:**
  - `flow_runs.wake_at TIMESTAMPTZ` (set only while a Delay waits), with a partial index on `wake_at WHERE status = 'WAITING' AND wake_at IS NOT NULL` for `DueRuns`.
  - `flow_runs.contact_name VARCHAR(255)`, for `{{contact.name}}` after a delay.
  - `paused_conversations (workspace_id, phone_number_id, contact_wa_id, paused, changed_at)`, primary key on the first three, workspace-scoped.
- **inbox-service `V8`:** `conversations.handled_by VARCHAR(10) NOT NULL DEFAULT 'BOT'` (`BOT` or `TEAM`), `handed_over_by_flow VARCHAR(255)` (the bot's name), `handover_note VARCHAR(500)`, `handed_over_at TIMESTAMPTZ`, `handled_by_changed_at TIMESTAMPTZ` (the same ordering rule as the engine's).
- **platform-service:** none; the steps live in the definition.

### Events and APIs

All three carry `eventId`, `workspaceId` and `occurredAt`, plus `phoneNumberId` and `contactWaId`. The engine doesn't know the inbox's conversation IDs, and the inbox finds a conversation by number and contact. Facts, so past tense (shared-events conventions). They replace the planned `conversation.handover.requested` and `conversation.takeover` in the catalogue.

- `conversation.handed_over` (flow-engine → inbox-service): `ConversationHandedOver(…, flowId, flowName, note)`, the note rendered like a message's text (so it can carry `{{vars.order}}`). Idempotent: the inbox keeps the newest by `occurredAt`.
- `conversation.taken_over` (inbox-service → flow-engine): `ConversationTakenOver(…, takenOverBy)`, the agent's name. The engine pauses and cancels the active run.
- `conversation.handed_back` (inbox-service → flow-engine): `ConversationHandedBack(…, handedBackBy)`. The engine unpauses.
- REST (inbox-service, through the gateway): `POST /api/inbox/conversations/{id}/take-over` and `POST /api/inbox/conversations/{id}/hand-back` (the inbox's paths start with `/api/inbox`; the plan first said `/api/conversations`), each 200 with the conversation, idempotent (taking a chat the team has changes nothing and publishes nothing). `GET` on conversations gains `handledBy`, `handedOverBy`, `handoverNote`, `handedOverAt`.

### Slices

Each slice runs end to end and can be shown to someone.

1. [x] **The bot hands over.** Hand over in the builder (card, note, checks), `HandOverStep`, `paused_conversations` with the engine going quiet, `conversation.handed_over`, and the inbox's state with the banner and the list mark. Check on staging: a new Help Bot, "help" → "Someone from our team will be with you shortly" → Hand over with a note. The inbox shows the banner with the note, and a later "pickup" gets no bot answer.
2. [x] **Take over and hand back.** The two endpoints and buttons, a reply taking over, the two events, and the engine pausing, cancelling and unpausing. Check on staging: hand back the chat from slice 1, and "pickup" starts Pickup Bot again. Start Bread Bot, then reply from the inbox while it waits: the bot stays quiet, and the run is CANCELLED.
3. [x] **Delay.** The step in the builder (amount and unit, checks, no loops through it), `V5`'s (planned as `V4`) `wake_at` and `contact_name`, `DelayStep`, `DueRuns` and waking, and messages during a delay. Check on staging: "remind" → "We'll remind you in a minute" → Delay 1 minute → "{{contact.name}}, here's your reminder!" arrives about a minute later. A message typed during the wait starts nothing.

### Risks

- **Hand back overtaking its takeover** on separate queues. Covered by `changed_at`, and worth a test with the events in the wrong order.
- **Waking without a message** touches how every step gets its context (Approach). It's slice 3's biggest unknown. If it gets messy, the steps should take a small context record instead of `MessageReceived`, as a refactor of its own first.
- **A forgotten handover** keeps bots quiet for that customer for good, until someone hands it back. The banner and the list mark are the safeguard; an automatic release is a follow-up.
- **A chat paused before 012 existed:** none. Every conversation starts as the bots', the column's default.
- **The scheduler under tests:** `@Scheduled` firing during unrelated tests. Turn it off by property in tests that don't need it, and call `DueRuns` directly in the ones that do.

## Implementation notes

### Slice 1: the bot hands over (2026-12-11)

- **shared-events:** `HandOverNode(id, position, note)`, type `handOver`, a null note defaulted to empty in the record (decisions.md, 2026-12-11). `ConversationHandedOver`.
- **platform-service:** `FlowChecker` gives Hand over no outputs, so a line from it is refused like any port a step lacks. Its note is at most 500 characters (`MAX_NOTE_LENGTH`) and goes through `textOf`, so `{{vars.x}}` and unknown `{{…}}` are checked as in any text.
- **flow-engine:**
  - `V4__paused_conversations.sql` and the `pause` package: `PausedConversation` (`change(paused, at)` ignores an older change), its repository, and `PausedConversations` (`pause`, `isPaused`).
  - `HandOverStep` fills the note in like a message, pauses the chat, publishes `conversation.handed_over` and returns `END`, a port no line can leave by, so the walk completes the run.
  - `FlowRunner.walk` and `runNode` take the `PublishedFlow` instead of its definition, for the bot's name.
  - `IncomingMessages` checks `isPaused` right after the dedupe row: a paused chat's message is recorded and goes nowhere, not even to a waiting run.
  - Differs from the plan: `V4` holds only `paused_conversations`. `wake_at` and `contact_name` come with slice 3, as `V5`.
- **inbox-service:**
  - `V8__conversation_handled_by.sql`. `Conversation.HandledBy` (`BOT`, `TEAM`) and `handedOver(flowName, note, at)`, which returns false for a change the conversation already has or an older one.
  - `TeamChats` stores it and pushes `ConversationChanged`. When the handover overtakes the customer's message, it throws and the retry finds the conversation, as `BotMessages` does.
  - `ConversationHandedOverListener` on `inbox-service.conversation.handed_over`. `ConversationDto` gains `handledBy`, `handedOverBy`, `handoverNote`, `handedOverAt`.
- **frontend:**
  - `HandOverNode` and `MAX_NOTE_LENGTH` in `flow.models.ts`. The `handOver` kind is last in the palette, with no output ports.
  - `HandOverCardBody` ("🐦 → 🙋 Your team takes it from here", and the note in italics). `HandOverInspector`: a three-row `MessageTextField` for the note, with the variables panel's insertions. The palette footer now says "Delay is hatching next."
  - Inbox: `handoverOf` in `inbox-display.ts` gives the banner's title ("Help Bot handed Lina Haddad to your team · 5 min ago") and note. `ChatView` shows it above the messages. The chat list shows a yolk "Team" pill.

### Slice 2: take over and hand back (2026-12-12)

- **shared-events:** `ConversationTakenOver(…, takenOverBy)` and `ConversationHandedBack(…, handedBackBy)`, both with the agent's name.
- **flow-engine:**
  - `PausedConversation.change` and `PausedConversations.pause` now return whether the change counted. There's a new `unpause`. A hand back with no row yet still saves one, so a takeover that arrives after it stays ignored.
  - `TeamChats` (in `pause`) handles both events, through `ConversationTakenOverListener` and `ConversationHandedBackListener` on `flow-engine.conversation.taken_over` and `.handed_back`. A takeover that counted cancels the contact's waiting run (`WaitingRuns.cancelFor`). One that didn't count cancels nothing: a run waiting now may have started after a later hand back.
  - Only a WAITING run is cancelled. A RUNNING one finishes its walk in milliseconds, and the pause stops it from starting again.
- **inbox-service:**
  - `V9__conversation_taken_over_by.sql`: not in the plan. The banner names the agent who took the chat, and V8 was already on staging.
  - `Conversation.takenOver(agent, at)` and `handedBack(at)` return false when nothing changes, so a second click publishes nothing. Both clear the last handover's bot, note and time. A bot's handover clears `takenOverBy`.
  - Agents' changes are made here, at the current time, so they don't need the `changed_at` comparison that the bot's late-arriving handover does.
  - `TeamChats.takeOver` and `handBack` publish the events inside the request's transaction, as a reply does. `ReplyService` and `TemplateSendService` call `takeOver(conversation, agent, sentAt)` after storing the message.
  - `POST /api/inbox/conversations/{id}/take-over` and `/hand-back` return 204, not 200 with the conversation as planned: the page reloads the list anyway. 404 for a chat it can't find.
  - `ConversationDto` gains `takenOverBy` and `takenOverAt`.
- **frontend:**
  - A "Take over" button in the chat header while bots have the chat. Its tooltip says replying takes it too.
  - "Hand back to the bots" in the banner. The banner for a taken chat says "Ahmad took over this chat · 5 min ago".
  - `InboxService.takeOver` and `handBack`. The page reloads the list after either, and shows "Couldn't change who has this chat…" if it fails.

### Slice 3: Delay (2026-12-12)

- **shared-events:** `DelayNode(id, position, amount, unit)`, type `delay`, with `Unit` (`MINUTES`, `HOURS`; a null unit defaults to minutes) and `duration()`.
- **platform-service:** `FlowChecker` gives Delay the output `next` and checks it lasts from 1 minute to 24 hours (`MIN_DELAY`, `MAX_DELAY`): "A delay can be from 1 minute to 24 hours." `FlowPaths` needed no code: a Delay isn't one of the waiting steps, so a loop through only a Delay is refused like any loop.
- **flow-engine:**
  - `V5__delayed_runs.sql`: `wake_at`, `contact_name`, and a partial index for due runs.
  - `FlowRun` keeps the contact's name from the message that started it. `sleepUntil(nodeId, wakeAt)` makes it WAITING on the Delay. `isAsleep`, `isDueAt`, `woke`.
  - `DelayStep` puts the run to sleep, so the walk stops there like on any waiting step.
  - `FlowRunner.wake` carries on from the Delay's `next`, with `FlowRun.wakeMessage()`: a stand-in `MessageReceived` built from the run. Its ID is `wake:<run>:<step>:<wake time in ms>`. It's new for each wake, also of the same Delay in a loop, and the same when a wake is retried, so the message IDs derived from it stay stable. That was enough: no step had to change, and the context record the plan feared needing wasn't.
  - `DueRuns` (`@Scheduled`, every 15 seconds, `hatch.engine.wake-every`; `@EnableScheduling` on `EngineApplication`) finds the workspaces with due runs with a native `findWorkspaceIdsWithDueRunsAcrossWorkspaces`. Then, in each workspace's scope, it wakes each due run in its own transaction: locked (`findWithLockById`) and checked again, since a second instance may have woken it or a takeover cancelled it. A run that fails to wake is logged as an error and tried again in the next round, without stopping the others.
  - Differs from the plan: no `FOR UPDATE SKIP LOCKED`. A lock taken by the query across workspaces would be gone by the time each run is woken in its own workspace's transaction. Locking and re-checking each run does the same job.
  - `IncomingMessages`: a message while the contact's run is asleep is recorded and starts nothing: "Message … starts no flow: run … is in a delay until …".
  - A takeover and turning the bot off cancel a sleeping run like any waiting one: it's WAITING too.
- **frontend:**
  - `DelayNode` and `DelayUnit` in `flow.models.ts`. In the palette before Hand over: a new Delay is 5 minutes.
  - `DelayCardBody` ("Waits **5 minutes**, then carries on", with the hourglass from Ask question's card). `delayLabel` says "1 hour" without a plural.
  - `DelayInspector`: a number and a minutes/hours select. An emptied number counts as 0 for publishing to refuse.
  - The palette's "hatching next" footer is gone.
- **Tests and the scheduler:** the plan said to turn `DueRuns` off in tests that don't need it. Not needed: it only wakes runs that are due, and the Delay tests set `wake_at` into the past and call `wakeDueRuns` themselves. If the scheduler gets there first, the lock and re-check make the second call do nothing.

## Problems faced

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

### 2026-12-11: the app's first bundle went over its 500 kB budget
**Problem:** `ng build` in slice 1 warned "bundle initial exceeded maximum budget… by 144 bytes with a total of 500.14 kB". It's a warning, so the build still succeeds.
**Why:** every screen is in the first bundle: the routes load their components eagerly. Each new step adds a card and an inspector, and Hand over's were the last few bytes.
**What we did:** nothing yet. Slice 2's buttons took it to 501.96 kB, and slice 3's Delay to 506.69 kB. Raising the budget would only hide the growth. Loading the flow builder and the inbox lazily (`loadComponent` in the routes) is the real fix, a small refactor of its own, raised with the user (Follow-ups).

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

### 2026-12-12: signed out by Keycloak, but stuck on the Status page
**Problem:** at slice 3's staging check, Hatch kept landing on the Status page with no way to sign in. Earlier checks in this feature looked like "a deploy signs you out"; this is what it really was.
**Why:** the gateway (up 4 days, so not restarted by the deploys) still had a session for the user, but Keycloak's session behind it had expired. Refreshing the token failed (`invalid_grant: Token is not active`, Keycloak event `REFRESH_TOKEN_ERROR`), and Spring's `ClientAuthorizationException` became a 500 on `/api/me`. The frontend's `signedInGuard` reads anything but 401 as "Hatch is unreachable" and shows the Status page, so it never sends the user to Keycloak.
**What we did:** signed in through `/api/auth/login/keycloak` directly to carry on with the check. The real fix is in the gateway (a failed refresh should mean signed out: 401, and the stale authorized client dropped). It belongs to 002 and went through `/bugfix` the same day: `EndedLoginFilter`, logged in 002's Bugs fixed.

## Bugs fixed

Log these as they happen, newest last. `/bugfix` adds them for you.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

### 2026-12-11: the inbox lost a handover that arrived with the bot's message
**Symptom:** on slice 1's staging check, Robin Fields sent "help". Help Bot answered and handed the chat over, and the engine went quiet. The inbox even logged "Conversation … was handed to the team". But the chat showed no banner and no Team mark, and its row still said `handled_by = BOT`.
**Cause:** a lost update. The customer's message, the bot's answer and the handover arrive on three queues and changed the same conversation within 17 ms (`IncomingMessageService`, `BotMessages`, `TeamChats`). Hibernate writes every column on update, so the two that loaded the row before the handover committed wrote back their old `handled_by`. The tests missed it because nothing else changed the conversation while the handover ran.
**Fix:** `@DynamicUpdate` on `Conversation`: an update writes only the columns it changed, so storing a message no longer touches the handover's columns. Robin's row was repaired on staging with the values its event carried.
**Test:** `HandoverTests.keepsTheHandoverWhenTheBotsMessageIsStoredAtTheSameTime`. It loads the conversation as `BotMessages` does, lets a handover commit on another thread, then moves the reply time. It failed with "expected TEAM but was BOT" before the fix.

### 2026-12-12: Take over and Hand back looked like plain browser buttons
**Symptom:** on slice 2's staging check, both buttons showed with the browser's grey border and system font.
**Cause:** `button-secondary` isn't a shared class. Each page styles its own buttons (`settings-page.scss`, `flows-page.scss`), and the chat view had no style for it.
**Fix:** a `.handover-button` pill in `chat-view.scss`, white on the banner's yolk. Deployed after the check; its look on staging wasn't checked again.
**Test:** none: specs don't check styles. A shared button style would stop this happening again (Follow-ups).

### 2026-12-12: the Delay card's hourglass sat below the text
**Symptom:** on slice 3's staging check, the card's "Waits 1 minute, then carries on" wrapped to two lines and the hourglass sat beside the second.
**Cause:** `.waits` centred its items, so the icon went to the middle of the wrapped text, which on a narrow card is the second line.
**Fix:** `align-items: flex-start` and a 2 px top margin on the icon in `delay-card-body.scss`. Deployed and checked on staging.
**Test:** none: specs don't check styles.

## Testing

- **Slice 1:**
  - platform-service 110: +3 in `FlowCheckerTests` (a Hand over with a note passes; a note over 500 is refused; a line after a Hand over is refused).
  - flow-engine 80: +2 in `BotAnswersTests` (hands the chat to the team with the note filled in, and the run completes; stays quiet once the chat is handed over).
  - inbox-service 53: +5 in the new `HandoverTests` (a new chat is the bots'; a handed-over chat shows the bot and its note; an older handover arriving late changes nothing; a handover that overtakes the customer's message waits for it; a handover survives the bot's message being stored at the same time, from Bugs fixed).
  - Frontend 228: +6 (`handoverOf` ×3, the inbox page's mark and banner ×2, a Hand over has no outputs).
  - The connector, simulator and gateway compile. `ng build` succeeds, with the budget warning above. The principles checker found nothing in 39 files.
  - Staging (2026-12-11):
    - Built Help Bot (flow ca6ceca6-…) in the builder: "help" → "Someone from our team will be with you shortly, {{contact.name}}." → Hand over with the note "Asked for help: {{contact.name}} wants a person". Published as v1.
    - The first try, as Robin Fields, found the lost handover (Bugs fixed).
    - After the fix, Casey Moore (a new contact) sent "help" and got the message. The engine paused the chat and the run completed. The inbox shows "Team" in the list, and above the chat: "Help Bot handed Casey Moore to your team · just now", "Asked for help: Casey Moore wants a person", "Bots stay quiet in this chat."
    - Casey's "pickup" 6 seconds later was stored in the inbox. The engine logged "starts no flow: the team has this chat", and no bot answered.
    - The same race happened again: the bot's message was stored 16 ms after the handover, and the row stayed TEAM. No WARN or ERROR in the logs.

- **Slice 2:**
  - Staging (2026-12-12):
    - **Hand back:** handed back Casey Moore's chat from slice 1. The banner and Team mark went away, and Take over came back. The engine logged "Bots answer the chat with 15550199002 … again".
    - **Pickup Bot answers again:** Casey's "pickup" started Pickup Bot, which asked "Pick up or delivery, Casey Moore?". Its run (090b2bde-…) was WAITING.
    - **A reply takes over:** replying from the inbox while that run waited ("Hi Casey, I'll sort your order out myself.") made the chat the team's: "Ahmad Nasser took over this chat · just now". The engine cancelled run 090b2bde-… 32 ms later and paused the chat.
    - **Bots stay quiet:** Casey then tapped "Pick up". The engine logged "starts no flow: the team has this chat", and no bot answered.
    - **Take over button:** used on Lina Haddad's chat, then handed back. The engine paused and unpaused it.
    - We used Pickup Bot's waiting run instead of Bread Bot's: it's the same check.
    - No WARN or ERROR in the logs. The buttons were unstyled (Bugs fixed).
  - flow-engine 83: +3 in `BotAnswersTests` (a takeover cancels the waiting run and the next answer starts nothing; a hand back lets Help Bot answer again; a takeover arriving after its hand back changes nothing).
  - inbox-service 58: +5 in `HandoverTests` (take over and the event; taking a chat the team has publishes nothing; hand back clears the handover and publishes; an agent's reply takes the chat; 404 for a chat it doesn't have).
  - Frontend 232: +4 (the taken-over banner title; Take over posts and reloads; Hand back posts and reloads, with no Take over shown; the error when it fails).
  - The platform, connector, simulator and gateway compile against the new events. The principles checker found one five-step chain in `HandoverTests`, now split.

- **Slice 3:**
  - platform-service 115: +5 in `FlowCheckerTests` (a Delay of a minute and of a day pass; nothing and more than a day are refused; a loop through only a Delay is refused). Also fixed the comment above the tests' `helpBot`, which described `tableBot` since slice 1.
  - flow-engine 86: +3 in `BotAnswersTests` (sleeps on a Delay and carries on with the contact's name once it's over; wakes nothing early; a keyword during a delay starts nothing).
  - Frontend 237: +5 (`delayLabel` ×2; a new Delay; the inspector sets the amount and unit; an emptied amount is 0).
  - The inbox, connector, simulator and gateway compile. The principles checker found nothing in 27 files.
  - **Staging check (2026-12-12), passed.** Built Remind Bot in the builder: "remind" → "We'll remind you in a minute." → Delay 1 minute → "{{contact.name}}, here's your reminder!". The card read "Waits 1 minute" and the inspector set the amount. Published it (v1), then texted from Lina Haddad on the simulator (her chat is the bots'):
    - "remind" at 23:54:20 got the first message, and the engine logged "Run f73526cf… sleeps on step … until 23:55:20". The run was WAITING with `wake_at` and `contact_name` "Lina Haddad".
    - "pickup" at 23:54:29 started nothing: "starts no flow: run f73526cf… is in a delay until 23:55:20".
    - `DueRuns` woke the run at 23:55:30, 10 s late, within its 15 s round. "Lina Haddad, here's your reminder!" reached the phone, the run was COMPLETED, and the inbox showed all four messages with the bot's two marked "Bot".
    - No WARN or ERROR in the engine, inbox, connector or platform logs.

- **Closing review (2026-12-12):** the `principles-reviewer` agent on 53 files found nothing mechanical and 13 naming and readability points. Fixed:
  - The inbox's `Handovers` is now `TeamChats`, the engine's name for the same job. In the frontend, `handoverOf`/`Handover` became `teamBannerOf`/`TeamBanner` (the banner shows take overs too), `handoverFailed` became `teamChangeFailed`, and `isTeams` became `isHandledByTeam`. The banner's label and SCSS comment now say "a chat the team has". Hand over stays the word for what a bot does.
  - Engine comments: why `FlowRunner.wake` reads the wake message before `woke()`; `resumed()` covers a Delay too; the wake message's *wamid* is what stays stable; `WaitingRuns` also ends runs asleep on a Delay. In `BotAnswersTests`, `helpBot`'s comment is back over it and `delayIsOver` sits with the other database helpers.
  - `ExpiredSessionTests` is now `EndedLoginTests`, like its filter. `cannotTakeOverAChatItDoesNotHave` is now `answers404WhenTakingOverAnUnknownChat`. An inbox spec that tested two things is now two. `FlowChecker`'s template-variable comment is back over its pattern.
  - Not a principles point, but fixed: the Delay inspector's `max` was 1440 even in hours. It's now 24 in hours.
  - Not changed: the bot's name on a handover is `flowName` on the event (what the engine knows), `handed_over_by_flow` in the inbox's table, and `handedOverBy` in its API. Making them one would rename a column that's on staging, for a field each side names correctly from where it stands. The banner's CSS classes keep `handover`: they're styling, not product words.
  - After the fixes: platform-service 115, flow-engine 86, inbox-service 58, gateway 23, connector 78 and simulator 49 (from the run just before), frontend 238 (the split spec is one more). The principles checker found nothing in the 21 files touched. Deployed; the inbox's banner, Team pill and Hand back look and work as before on staging.

## Decisions

- [2026-12-11: Hand over to a human and Delay move from 011 to their own feature (012)](../../decisions.md)
- [2026-12-11: The engine keeps its own record of which chats the team has, fed by events](../../decisions.md)
- [2026-12-12: Replying to a chat takes it over from the bots](../../decisions.md)
- [2026-12-12: A Delay is a database poll in the engine, and a woken run gets a stand-in message](../../decisions.md)

## Follow-ups

- Release a taken-over chat back to the bots on its own after a quiet spell (open question in inbox-service.md). Until then a forgotten handover keeps bots quiet for that customer.
- The fun bits the product doc planned but we didn't build: the bird flying back on hand back, and a "Team player" badge (milestone 6).
- Waiting until a time of day ("tomorrow at 9") and delays longer than 24 hours, if businesses ask.

- ~~One shared button style (primary, secondary, quiet) in `styles.scss`, instead of a copy per page (Bugs fixed, 2026-12-12).~~ Done in 016 slice 1 (2026-12-13).
- Load the flow builder and the inbox lazily, so the first bundle stops growing with every step (Problems faced, 2026-12-11).

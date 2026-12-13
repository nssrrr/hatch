# 014 Dashboard and activity feed: technical

> **Status:** done · **Services:** platform-service, flow-engine, shared-events, frontend · **Started:** 2026-12-12 · **Done:** 2026-12-12
> Business side: [product.md](product.md)

## Summary

The dashboard stops being a placeholder. platform-service keeps an activity feed per workspace: items it writes itself when a bot is published or turned off, and items it writes from events (a number connected, the first customer message, message milestones, a bot's chat milestones). It also counts messages and finished runs so it can show a few quick numbers. The frontend's Dashboard page shows the feed as a social timeline and the numbers above it. flow-engine gains one event, `flow.run.completed`. The gateway already routes `/api/activity/**` to platform-service, so it doesn't change.

## Plan

### Approach

- **platform-service owns the feed**, as its knowledge file already says (gamification and the activity feed live there). One table of items, each scoped to a workspace through `@TenantId`.
- **Two ways in.**
  - What platform does itself (publish, turn off) is written in the same transaction as the change, in `PublishService`, so the feed never shows a publish that rolled back.
  - Everything else comes from events, through listeners that run in `WorkspaceScope.run(event.workspaceId(), ...)`. Each listener has its own queue with a dead-letter queue, as in the other services.
- **Idempotent by design.**
  - Every item has a `dedupe_key`, with `UNIQUE (workspace_id, dedupe_key)`: `published:<flowId>:<version>`, `number:<phoneNumberId>:<eventId>`, `messages:100`, `runs:<flowId>:50`. A repeated event or a milestone reached twice can't make a second item.
  - Counters move once per event: the event's ID is remembered in the same transaction (a small processed-events table), and a repeat is skipped.
- **Messages are counted, never listed one by one.** A busy number would flood the feed. The first customer message is an item, then the milestones 10, 50, 100, 500, 1000, and every 1000 after that.
- **The feed is read over REST, newest 50, no live push.** The page loads it on every visit. A live feed would mean a second WebSocket or teaching inbox-service about activity, which isn't worth it for this.
- **An item stores what happened, not a finished sentence.** Kind, actor, bot and details (version, number, count) go in the item. The frontend writes the sentence, so the wording can change without migrating data, and bot names come from `flows` when the feed is read, so a renamed bot shows its current name.

Rejected:
- An item per message: floods the feed, and the inbox already shows every message.
- Building the feed in the frontend from the other services' APIs: one more call per section, no history, and no milestones.
- A separate activity service: CLAUDE.md puts gamification in platform-service, and one more service needs your OK for little gain.
- Reading the run counts from flow-engine over REST: one service reading another's data on every dashboard view; an event is the pattern we already use.

### Changes per service

| Service | Change |
|---|---|
| shared-events | `FlowRunCompleted(eventId, workspaceId, occurredAt, flowId, version, runId)`, routing key `flow.run.completed`. |
| flow-engine | Publishes `flow.run.completed` when a run ends as completed (`FlowRun.completed()`), before the run's transaction commits, as other events are published. |
| platform-service | `activity/` package: `ActivityItem` entity and repository, `ActivityService` (record an item, read the feed), `ActivityController` (`GET /api/activity`, `GET /api/activity/numbers`), listeners for `account.connected`, `message.received` and `flow.run.completed`, the counters. `PublishService` records publish and turn-off. |
| frontend | `dashboard/`: `DashboardPage` (replaces `ComingSoonPage` on `/dashboard`), `ActivityService` with typed models, a feed item component that writes each kind's sentence, the empty state with the bird, and later the quick numbers row. Lazy-loaded if the bundle budget needs it. |
| gateway | None: `/api/activity/**` already goes to platform-service. |

### Data

All in platform-service, new Flyway migrations. Two new tables plus a small one for dedupe; this is the schema change that needs your OK.

- `activity_items` (V4): `id`, `workspace_id` (FK to `workspaces`, `@TenantId`), `kind` (text: `FLOW_PUBLISHED`, `FLOW_TURNED_OFF`, `NUMBER_CONNECTED`, `FIRST_MESSAGE`, `MESSAGES_MILESTONE`, `RUNS_MILESTONE`), `occurred_at`, `actor_user_id` (nullable, FK to `users`), `flow_id` (nullable, no FK so a deleted bot keeps its history), `details` (JSONB: version, display number, contact name, count), `dedupe_key`. `UNIQUE (workspace_id, dedupe_key)` and an index on `(workspace_id, occurred_at DESC)`.
- `activity_counts` (slice 2): `workspace_id` (`@TenantId`), `day` (date, UTC), `messages_received`, `runs_completed`, primary key `(workspace_id, day)`. Totals for milestones are sums; "this week" is the last 7 rows. Per-bot run totals: `flow_run_counts` (`workspace_id`, `flow_id`, `runs_completed`) in slice 3.
- `processed_events` (slice 2): `event_id` primary key, `processed_at`. Lets a counter skip an event it has already counted. Not workspace data, so not tenant-scoped.

### Events and APIs

- **New event:** `flow.run.completed` (flow-engine → platform-service). Goes into `claude-kit/knowledge/shared-events.md` when slice 3 builds it, replacing the planned `flow.run.started` / `completed` / `failed` row. Only `completed` for now; started and failed wait until something needs them.
- **Listened to, already published:** `account.connected` (`AccountConnected`: `phoneNumberId`, `displayNumber`, `verifiedName`) and `message.received`. New queues `platform-service.account.connected`, `platform-service.message.received`, `platform-service.flow.run.completed`, each with a `.dlq`.
- **`GET /api/activity`**: the newest 50 items of the current workspace: `{ id, kind, occurredAt, actor: { name } | null, flow: { id, name } | null, details }`.
- **`GET /api/activity/numbers`** (slice 4): `{ liveBots, messagesThisWeek, chatsFinishedThisWeek }`.

### Slices

Each slice runs end to end and can be shown on staging.

1. [x] **The dashboard and its first items.** V4 `activity_items`; `PublishService` records publish and turn-off with who did it; `GET /api/activity`. The Dashboard page shows the feed (avatar, sentence, "5 min ago"), and a click on a bot's item opens it in the builder. Empty state: the bird says the nest is quiet and points to Connect a number and Hatch a new bot. Demo: publish a bot, turn it off, see both on the dashboard.
2. [x] **Numbers and messages.** Listeners on `account.connected` and `message.received`, the daily counts and processed events. Items: number connected, the first customer message (with the contact's name), message milestones. Highlighted milestone cards with a small celebration. Demo: a fresh workspace connects the simulator's number and a pretend customer writes.
3. [x] **Bots' milestones.** `FlowRunCompleted` in shared-events, the engine publishes it, platform counts per bot and adds "Welcome Bot just handled 10 / 50 / 100 chats 🎉". Demo: run the simulator's bot until it passes 10.
4. [x] **Quick numbers.** `GET /api/activity/numbers` and the row above the feed: live bots, messages this week, chats finished this week.

### Risks

- **Volume:** every `message.received` now also reaches platform-service, one more queue and a counter write per message. Fine at our scale; if it ever isn't, count in batches.
- **Duplicates:** a counter that counts an event twice is wrong forever, so the processed-events check must sit in the same transaction as the counter update. Milestone items rely on the `dedupe_key`.
- **Milestones in a race:** with one consumer per queue there's no race today. If consumers are scaled, the unique `dedupe_key` still stops a second item; the insert has to treat that conflict as "already there", not as a failure.
- **Engine timing:** the engine publishes before its transaction commits, like its other events, so a rare rollback could count a run that didn't finish. Acceptable for a milestone counter.
- **Bundle size:** the app is already at 523 kB against its 500 kB budget. A new page adds more, so the dashboard may be the right time to lazy-load routes.
- **Empty workspaces:** staging's workspaces have history from before this feature, which the feed won't show. Items start from the deploy; there's no backfill.

## Implementation notes

### Slice 1 (2026-12-12)

- **platform-service, `activity/`:**
  - `V4__activity_items.sql`: the table as planned, plus the index `activity_items_newest_first`.
  - `ActivityItem` (entity, `Kind` enum), `ActivityDetails` (the typed JSON: only `version` so far, nulls left out), `ActivityRepository.findNewest()` (one JPQL query joining `User` and `Flow` for the names, `limit 50`), `ActivityRow`, `ActivityItemDto`, `ActivityService`, `ActivityController` (`GET /api/activity`).
  - `ActivityService.flowPublished` / `flowTurnedOff` need a transaction already open (`Propagation.MANDATORY`), so they always share the publish's.
- **Differs from the plan:** the actor is stored as `actor_keycloak_id` (the token's `sub`), not `actor_user_id`, and the feed joins `users` on `keycloak_id`. Publishing already has the `sub` (`flow_versions.published_by` stores it the same way), so no lookup is needed on publish, and an actor without a `users` row just shows as "Someone" instead of failing the publish.
- `PublishService` records both items; `unpublish` now takes the caller's `sub` (`FlowController` passes it).
- **frontend, `dashboard/`:** `DashboardPage` (replaces the placeholder on `/dashboard`; a one-minute clock moves "5 min ago" on), `ActivityItemView` (`li[hatch-activity-item]`: initials avatar, the sentence from a per-kind lookup, the bot's name as a link to the builder, the version, the time), `ActivityService` (`httpResource` with the workspace header), `activity.models.ts`. It reuses `timeAgo` from the inbox and `initialsOf` from auth. The empty state is the egg with Connect a number (`/settings`) and Hatch a new bot (`/flows`).
- `coming-soon/` is deleted: the Dashboard was its last user.
- The look follows the 2026-12-12 sharper style: one 1px-bordered panel with `--radius-panel` and `--shadow-raised`, rows split by 1px lines, no animation.

### Slice 2 (2026-12-12)

- **platform-service gets its first listeners:**
  - `tenancy/WorkspaceScope`, copied from inbox-service; `WorkspaceTenantResolver` now uses it first.
  - Queues `platform-service.account.connected` and `platform-service.message.received`, each with a `.dlq`, in `MessagingConfig`; listener retry in `application.yml`, as in inbox-service.
  - `ActivityListeners` puts each event in its workspace's scope; `ActivityEvents` does the work in one transaction.
- **`V5__activity_counts.sql`:** `activity_counts` (`id` plus `UNIQUE (workspace_id, day)`, since `@TenantId` doesn't sit well in a composite key) and `processed_events`. `ActivityCount` (`@TenantId`), `ProcessedEvent` (no tenant).
- **Once per event:** `ActivityEvents.firstTime` skips an event whose ID is already in `processed_events`, and saves it in the same transaction as the count.
- **Messages:** the day's count goes up (`LocalDate` of `occurredAt` in UTC), then the total is summed across days. Total 1 adds `FIRST_MESSAGE` with the contact's name; 10, 50, 100, 500 and every 1000 after add `MESSAGES_MILESTONE` (`ActivityEvents.isMilestone`). Dedupe keys `first-message` and `messages:<n>`.
- **Numbers:** every `account.connected` adds `NUMBER_CONNECTED` (key `number-connected:<eventId>`), so connecting again shows too. The event doesn't say who connected it, so there's no actor.
- `ActivityDetails` gains `number`, `businessName`, `contactName` and `count`.
- **frontend:**
  - `activity-display.ts` builds each kind's sentence as parts (text, strong, bot, gone) from a lookup per kind, plus its tone (`live`, `quiet`, `milestone`).
  - `ActivityItemView` renders the parts with `@for` and `@switch`, and shows the bird instead of initials when no one did it.
  - Milestones get a yolk-soft background and a 3px yolk edge, with no animation.

### Slice 3 (2026-12-12)

- **`FlowRunCompleted(eventId, workspaceId, occurredAt, flowId, version, runId)`** in shared-events, routing key `flow.run.completed`. Only completed runs: failed, cancelled and expired runs send nothing yet.
- **flow-engine:** `FlowRunner.walk` sends it right after `run.completed()` (`announceCompleted`), inside the run's transaction like every other event the engine sends. A run that ends through Hand over counts as completed, and a run woken from a Delay sends it when it finishes.
- **platform-service:**
  - Queue `platform-service.flow.run.completed` with a `.dlq`, and `ActivityListeners.onFlowRunCompleted`.
  - `V6__flow_run_counts.sql`: one row per bot (`UNIQUE (workspace_id, flow_id)`, no FK to `flows`, so the count outlives the bot), entity `FlowRunCount`.
  - `ActivityEvents.runCompleted` counts the chat for the day (`activity_counts.runs_completed`, for slice 4's numbers) and for its bot. The bot's total uses the same milestones as messages, so `isMilestone` now takes any total.
  - New kind `RUNS_MILESTONE`, with the bot as `flow_id` and `count` in the details; dedupe key `runs:<flowId>:<n>`.
- **frontend:** `RUNS_MILESTONE` reads "Welcome Bot has handled 10 chats 🎉", with the bot's name linking to it, the bird and the milestone tone.
- **Differs from the plan:** "has handled", not "just handled", since the item stays in the feed long after.

### Slice 4 (2026-12-12)

- **platform-service:** `GET /api/activity/numbers` (`ActivityController.numbers`) returns `ActivityNumbersDto(liveFlows, messagesReceived, runsCompleted, since)`.
  - Live bots: `ActivityRepository.countLiveFlows`, a JPQL count of `Flow` with a `liveVersion`. The tenant filter applies to `Flow` like any entity.
  - The week: `ActivityCountRepository.sumSince` sums `activity_counts` into `ActivityWeek`.
- **"This week" means the last 7 days in UTC, today included**, not the calendar week, so the numbers never drop to zero on a Monday. `since` comes back with the numbers.
- **frontend:** `ActivityService.numbers()`, a second `httpResource`. `DashboardPage.tiles` turns it into three tiles ("Live bots", "Messages this week", "Chats finished this week"), shown in a `<dl>` above the feed. They show only with the feed: a quiet nest has nothing to count, and if the numbers fail to load, the feed still shows.

### Differs from the plan

- `actor_keycloak_id` instead of `actor_user_id` (slice 1).
- `activity_counts` has its own `id` plus `UNIQUE (workspace_id, day)`, not a composite key (slice 2).
- A connected number's dedupe key is `number-connected:<eventId>`: the event ID alone already makes it unique (slice 2).
- The numbers are `{ liveFlows, messagesReceived, runsCompleted, since }`, named like the entities and count columns, not `liveBots`, `messagesThisWeek` and `chatsFinishedThisWeek`, and with the first day they cover (slice 4, renamed at the close). The page still says "Live bots".
- "has handled", not "just handled" (slice 3).

## Problems faced

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

### 2026-12-12: Checking the feed turned off the demo bot
**Problem:** to make feed items on staging, Preorder Bot (013's demo) was turned off and then published again. Publishing was refused, because its draft had picked up an unconnected Delay step (`n1d8s7a`) since version 6, from trying the new palette. The bot stayed off until that step was removed (with the user's OK) and it was published as version 7.
**Why:** publishing always publishes the draft, not the last version, so turning a bot off and on again only works while its draft is still ready.
**What we did:** for checks, use a bot made for the check, or look at the draft before turning a live bot off.

### 2026-12-12: Spaces in sentences built from pieces
**Problem:** twice, a spec caught a sentence with a space too few or too many: "Welcome Bot· version 3" in slice 1, then "Sunny Side Bakery ’s number  +1 555…" in slice 2.
**Why:** Angular drops whitespace-only text between elements and `@` blocks, and turns the newline and indentation around `{{ }}` into a space.
**What we did:** every piece is its own element, and the spaces live inside the values. Added to the frontend knowledge file's Gotchas.

### 2026-12-12: The principles hook stopped a test run without saying so
**Problem:** slice 3's first backend run printed empty test counts. The hook had flagged a 5-call MockMvc chain in a new test helper, and since the command chained the check and Maven with `&&`, Maven never ran.
**Why:** a non-zero exit from the check ended the chain, and the summary lines after it ran in the wrong folder.
**What we did:** split the chain into named steps and ran the suites again. Run the check on its own before a long test run.

## Bugs fixed

Log these as they happen, newest last. `/bugfix` adds them for you.

### 2026-12-12: A day's message count and chat count could overwrite each other
**Symptom:** none seen. The principles review at the close spotted it in `ActivityEvents`.
**Cause:** `message.received` and `flow.run.completed` are handled on separate listener threads, and both load the day's `activity_counts` row, add one in memory and save it. Hibernate's UPDATE writes every column from the copy it loaded, so if the two interleave, the later save puts back the other's old count. A message and the finished chat it causes often arrive together.
**Fix:** `@Version` on `ActivityCount` (`V7__activity_counts_version.sql`). The later save now fails, its transaction rolls back with its `processed_events` row, and the listener's retry counts it again.
**Test:** `countsMessagesAndFinishedChatsThatArriveTogether` sends 30 of each, interleaved, and expects 30/30. It didn't fail before the fix, even at 150 rounds, since the window is a few milliseconds, so it guards the behaviour but doesn't prove the race. It did show the related clash: two first events of a day both inserting the row, where the unique key fails one and the retry counts it.

### 2026-12-12: The bird spilled out of its avatar in the feed
**Symptom:** on staging, the first-message item's bird was drawn at full size over the next rows, instead of inside its 32px circle.
**Cause:** the mascot is 120px wide unless its parent sizes it, and `.bird` set only padding. The specs check the bird is there, not its size.
**Fix:** `.bird` hides overflow and sizes the mascot to 26px, as the inbox's bot avatar does (`activity-item.scss`).
**Test:** checked by hand on staging (avatar 32×32, bird 26×26). A layout size isn't something the unit tests measure.


## Testing

### Slice 1 (2026-12-12)

- `ActivityFeedTests` (platform-service, 6): a publish with who did it and the version; turning off, newest first; the bot's current name after a rename; nothing for a refused publish; nothing for turning off a bot that's off; another workspace's items kept out. platform-service: 137 tests, all passing.
- `dashboard-page.spec.ts` (6): asks for the current workspace's feed; the quiet nest with both first steps; the sentence and the avatar's initials; the link to the builder; "Someone" and a gone bot without a link; the error. Frontend: 262 tests, all passing. `ng build` passes with a warning: 531 kB against the 500 kB budget.
- On staging: the dashboard showed the quiet nest, then "Ahmad Nasser turned off Preorder Bot · version 6 · just now". After Preorder Bot was published again as version 7, the feed showed "Ahmad Nasser published Preorder Bot · version 7 · just now" above the turn-off ("15 min ago"), both linking to the bot in the builder.

### Slice 2 (2026-12-12)

- `ActivityEventsTests` (platform-service, 5): a connected number with no actor; the first message with the contact's name; the tenth message is a milestone, and the feed holds only those two items; a message delivered twice counts once; which totals are milestones. platform-service: 142 tests, all passing.
- `dashboard-page.spec.ts` (+3): the connected number's sentence with the bird; the first message as a milestone; a message milestone above a publish. Frontend: 265 tests, all passing. `ng build` passes with the bundle warning (532.85 kB).
- On staging: deployed, and both new queues have a consumer and an empty dead-letter queue. Maya wrote "Just checking in" from the simulator's pretend phone, and the dashboard showed "Your first customer message arrived, from Maya 🎉" as a highlighted milestone with the bird, above the version 7 publish and the version 6 turn-off. The bird first spilled out of its avatar (Bugs fixed); after the fix it sat inside the 32px circle.
- Not checked on staging: a connected number's item, since that needs reconnecting a number with its token. `ActivityEventsTests` covers it.

### Slice 3 (2026-12-12)

- `BotAnswersTests` (flow-engine, +2): a finished run sends `flow.run.completed` with its workspace, bot, version and run ID; a run in a Delay sends nothing until it wakes and finishes. flow-engine: 130 tests, all passing.
- `ActivityEventsTests` (platform-service, +2): a bot's tenth finished chat adds `RUNS_MILESTONE` with the bot's name and 10, and nothing else; a finished chat delivered twice counts once, for the bot and for the day. platform-service: 144 tests, all passing.
- `dashboard-page.spec.ts` (+1): the bot milestone's sentence, tone and link. Frontend: 266 tests, all passing.
- On staging: Maya sent "greet" ten times from the simulator's pretend phone. `flow_run_counts` showed Greeting Bot at 5 halfway, and the dashboard then showed "Greeting Bot has handled 10 chats 🎉" (linking to the bot) and "Your customers have sent 10 messages 🎉", both highlighted, above slice 2's first message. That also checked slice 2's message milestone, which hadn't been seen on staging yet.

### Slice 4 (2026-12-12)

- `ActivityNumbersTests` (platform-service, 4): only live bots count; the last 7 days add up with today in and the 8th day out; zeros for a new workspace; another workspace's numbers stay out. platform-service: 148 tests, all passing.
- `dashboard-page.spec.ts` (+3): the three tiles above the feed, with thousands separated; none in a quiet nest; the feed still shows when the numbers fail. Frontend: 269 tests, all passing. `ng build` passes with the bundle warning (534.56 kB).
- On staging: the row read Live bots 11, Messages this week 11, Chats finished this week 10, matching `flows` and `activity_counts` in the database.

### Close-out (2026-12-12)

- **Principles review** (`principles-reviewer`, 36 files, hook clean): 22 findings.
  - Fixed: the run count's names in `ActivityEvents` (`runCount`, `runsCompleted`); `liveBots` → `liveFlows`; `ActivityService.newest`'s one-line loop; `startOf` factories replaced by constructors; what-comments in `ActivityController`; MockMvc and response chains in the three platform tests; `FlowRunCompleted`'s comment; `BotAnswersTests.listenTo` and `completionCount`; `feedRequest` inlined; `tilesOf` takes `ActivityNumbers`; `hasTiles`; the `quiet` tone renamed `off`; `NO_BUSINESS`; the spec's stray request check and hardcoded header.
  - Not changed: `FLOW_TURNED_OFF` stays, since "turn off" is the product's word and rows already use it (noted in decisions.md). `V5`'s comment stays, since editing an applied migration breaks Flyway's checksum on staging. `timeAgo` stays in `inbox/inbox-display`, since moving it would change the inbox's files (Follow-ups).
  - And a real bug: the lost count between the two listeners (Bugs fixed).
- **Tests after the fixes:** flow-engine 130, platform-service 149, frontend 269, all passing; `ng build` passes with the bundle warning.
- **On staging after the fixes:** `V7` applied. One more "greet" from the simulator moved the numbers to 12 messages and 11 chats, and the turned-off item has the `off` tone.
- **Only checked by hand:** the bird's size in its avatar, and how the numbers row and the milestones look. Not seen on staging: a connected number's item.

## Decisions

- [The activity feed stores what happened, not sentences](../../decisions.md) (2026-12-12)
- [Messages and finished chats are counted, never listed, and counting starts at the deploy](../../decisions.md) (2026-12-12)
- ["This week" on the dashboard is the last 7 days](../../decisions.md) (2026-12-12)
- `FLOW_TURNED_OFF` kept at the close: see the first entry's last line.

## Follow-ups

- ~~The bundle is 534.56 kB against its 500 kB budget (523 kB before this feature, with the restyle's changes in between). Lazy-loading the sections' routes is the obvious cut, and a change of its own.~~ Done 2026-12-12, after 015: every page is lazy-loaded, and the first download went from 543 kB to 313 kB (frontend knowledge file).
- The empty state says "Start by connecting your WhatsApp Business number" even in a workspace that has one. The feed now knows about numbers, so the empty state could pick the right first step.
- No backfill: on staging, the first message after slice 2's deploy shows as the workspace's "first customer message", although its chats are older. Counting starts at the deploy.
- Not seen on staging: a connected number's item (needs reconnecting a number with its token). `ActivityEventsTests` covers it.
- `flow.run.started` and `flow.run.failed` are still planned; 015's XP may want them.
- `timeAgo` lives in `inbox/inbox-display.ts` and the dashboard imports it from there. Move it to `shared/` when one of the two is next changed.
- `FlowRunCount` has no `@Version`: only the run listener changes it, with one consumer. If that queue ever gets more consumers, or platform-service runs twice, it needs one too, like `ActivityCount`.
- The numbers use UTC days. When workspaces get a time zone, "this week" and the milestones' days should follow it.

- 015, gamification: XP, levels (egg → chick → fledgling → bird), badges, streaks, the onboarding checklist and the celebration when a bot goes live. It builds on this feature's events and shows on the same dashboard.

# 015 Gamification: technical

> **Status:** done · **Services:** platform-service, frontend · **Started:** 2026-12-12 · **Done:** 2026-12-12
> Business side: [product.md](product.md)

## Summary

platform-service turns what 014 already sees into progress for the workspace: badges and a getting-started checklist, read over `GET /api/progress` and shown on the dashboard beside the feed. No XP and no levels: slice 1 built them, and they were taken out the same day. No streaks and no badge in the publish celebration either: slices 3 and 4 were dropped once badges shipped (Implementation notes; decisions.md, 2026-12-12). The only new input is a listener on the existing `message.send`, for replies and templates sent from the inbox. No new event, no new service.

## Plan

### Approach

- **Progress belongs to the workspace, not the person.** Events don't say which team member did something (`MessageSend.Sender` is only `AGENT` or `BOT`, and `account.connected` has no actor). A shared nest also fits a team better than a race between colleagues.
- **One place awards everything.** A `Progress` service in platform-service is called from the same places that write 014's feed items: `PublishService` (in the publish's transaction) and `ActivityEvents` (in the event's transaction, after the processed-events check). Badges and active days are written in that same transaction, so they never drift from the feed.
- ~~**XP is a ledger, not a number.** Each award is a row with its points, its reason and a `dedupe_key` (`UNIQUE (workspace_id, dedupe_key)`), so an award can't be given twice, and the total is a sum. The ledger also explains the total ("+50 XP: Welcome Bot went live").
- **What earns XP** (built only from actions that are real work, so it can't be farmed):

  | Action | XP | Once per |
  |---|---|---|
  | A number connected | 50 | number |
  | A bot goes live for the first time | 50 | bot |
  | The first customer message | 20 | workspace |
  | A message milestone (10, 50, 100, 500, every 1000) | the milestone ÷ 2, at most 200 | milestone |
  | A bot's chat milestone (10, 50, 100, …) | the same | bot and milestone |
  | A reply from the inbox | 2 | message, at most 20 a day |
  | A template sent from the inbox | 5 | message, at most 25 a day |
  | An active day (the streak goes on) | 10 | day |

  Republishing a live bot earns nothing, so publishing again and again doesn't count.
- **Levels are four stages with fixed thresholds:** Egg 0, Chick 150, Fledgling 600, Bird 2000. `GET /api/progress` returns the stage and its floor and ceiling, so the bar needs no maths in the browser. Sub-levels can come later.~~ **XP and levels were taken out on 2026-12-12**, after slice 1 shipped them. Kept here crossed out so the report can tell the story.
- **Badges are rows** (`UNIQUE (workspace_id, badge)`), earned at the same moments: `NUMBER_CONNECTED`, `FIRST_BOT_LIVE`, `FIRST_MESSAGE`, `FIRST_INBOX_REPLY`, `FIRST_TEMPLATE_SENT`, `HUNDRED_MESSAGES`, `FIRST_BOT_CHAT` (a bot's first finished chat), `WEEK_STREAK`. Each earned badge is also a feed item.
- **The streak is derived, not stored.** A day is active when the team publishes a bot, replies from the inbox or sends a template from it. `activity_counts` gets a `team_actions` column (per UTC day, from 014). The current streak counts back from today, or from yesterday if today has no action yet; the response says whether today counts, so the dashboard can say "keep it going".
- **The checklist is derived from badges:** connect a number, hatch your first bot, get your first customer message, reply from the inbox, send a template. No storage of its own, so it can never disagree with the badges.
- **The celebration already exists** (009's `PublishCelebration`). The publish response gains the badges the publish earned, and the celebration shows them.

Rejected:
- XP per person: events don't carry who did it, and it invites a leaderboard nobody asked for.
- A stored XP total or streak counter: it drifts from what happened; sums and counts over a few hundred rows are cheap.
- Gamification in a service of its own: CLAUDE.md puts it in platform-service, next to the feed it shares data with.
- XP for every customer message: a busy number would level up without anyone doing anything.

### Changes per service

| Service | Change |
|---|---|
| platform-service | `progress/` package: `Badge` entity and repository, `Progress` (award badges, read progress), `ProgressController` (`GET /api/progress`). `PublishService` and `ActivityEvents` call `Progress`. A listener on `message.send` (queue `platform-service.message.send`, with a `.dlq`) for agent replies and templates. The publish response gains `earned`. |
| frontend | `dashboard/`: the streak, the badges (earned and still to get), the checklist with its progress bar; `ProgressService` and typed models. `flows/`: `PublishCelebration` shows badges earned. A new feed sentence for badges. |
| shared-events, flow-engine, gateway, others | None. `/api/progress/**` already goes to platform-service. |

### Data

platform-service, new Flyway migrations after 014's (V7 onwards, or the next free number when 015 starts):

- ~~`xp_awards`~~ (`V8`, dropped again by `V9`): `id`, `workspace_id` (`@TenantId`, FK), `reason` (text: `NUMBER_CONNECTED`, `BOT_LIVE`, `FIRST_MESSAGE`, `MESSAGES_MILESTONE`, `RUNS_MILESTONE`, `INBOX_REPLY`, `TEMPLATE_SENT`, `ACTIVE_DAY`), `points`, `flow_id` (nullable), `occurred_at`, `dedupe_key`, `UNIQUE (workspace_id, dedupe_key)`.
- `badges`: `id`, `workspace_id` (`@TenantId`, FK), `badge` (text), `earned_at`, `UNIQUE (workspace_id, badge)`.
- `activity_counts.team_actions` (int, default 0): a new column on 014's table.
- `activity_items.kind` gains `BADGE_EARNED` (text column, no migration needed).

### Events and APIs

- **Newly listened to:** `message.send` (already published by inbox-service and flow-engine). Only `sender = AGENT` counts; `type` says reply or template. Dedupe through 014's `processed_events`.
- **`GET /api/progress`:** `{ badges: [{ badge, earnedAt }], streak: { days, today }, checklist: [{ step, done }] }`.
- **`POST /api/flows/{id}/publish`** response gains `earned: { badges: [] }`.
- No new events.

### Slices

Each slice runs end to end and can be shown on staging.

1. [x] ~~**XP and the growing bird.** `xp_awards`; awards for a number connected, a bot's first time live, the first message and the milestones, written where 014 writes its items; `GET /api/progress` with XP and stage. The dashboard's level card: the bird in its stage (egg, cracked egg, hatched bird; the hatched bird with its wings for Bird until new art exists), the stage name, "120 / 150 XP to Chick" and a bar. Demo: publish a new bot and watch the XP and the bar move.~~ Built, then taken out (2026-12-12).
2. [x] **Badges and the checklist.** (2026-12-12; with a backfill, see Implementation notes) `badges`, the `message.send` listener (inbox replies and templates), `BADGE_EARNED` feed items, and `GET /api/progress` (back, with badges and the checklist). The dashboard shows the checklist with its progress bar until it's done, and the badges (earned, then greyed out). Demo: reply from the inbox and send a template; both checklist steps tick, and two badges appear.
3. [ ] ~~**Streaks.** `team_actions` per day, the streak in `GET /api/progress` and the `WEEK_STREAK` badge. The dashboard shows "3-day streak" and whether today counts yet. Demo: act today, and the streak shows today counted.~~ Dropped (2026-12-12).
4. [ ] ~~**Celebrations.** The publish response's `earned`; the publish celebration shows any new badge. Demo: hatch a new bot in a fresh workspace and see the badge in the celebration and the feed.~~ Dropped (2026-12-12).

### Risks

- **Building on 014 while it closes:** 015 changes files 014 is still finishing (`activity/`, `PublishService`, the dashboard, `MessagingConfig`). Building starts once 014 is closed, so the two never write the same files at once.
- **UTC days:** a business far from UTC sees its "day" roll over at an odd hour. Acceptable for now; a workspace time zone is a follow-up.
- ~~**No backfill:** like 014's feed, progress starts at the deploy. Staging's workspaces start with no badges even though they've done a lot. We could award badges for existing published bots on first read, but that's guessing history; left out unless the demo needs it.~~ Slice 2 backfills what platform-service can prove (Implementation notes).
- **Bundle size:** already over the 500 kB budget; the dashboard grows again. Lazy-loading routes (014's follow-up) gets more urgent.
- **Restraint:** the design is now enterprise-first (decisions.md, 2026-12-12). Badges and the streak must stay calm: no pop-ups mid-work, no bouncing, small and on the dashboard.

## Implementation notes

What we actually built, and where it differs from the plan. The key classes and files, and what each one is for.

### Slice 1: XP and the growing bird (2026-12-12)

- **`V8__xp_awards.sql`:** the ledger. One row per award: `reason`, `points` (> 0), `flow_id` (no FK, like `activity_items`), `occurred_at`, `dedupe_key` with `UNIQUE (workspace_id, dedupe_key)`. XP is the sum, never stored.
- **`progress/` in platform-service:**
  - `Stage`: EGG 0, CHICK 150, FLEDGLING 600, BIRD 2000; `Stage.of(xp)`, `floor()`, `nextFloor()` (null for BIRD).
  - `XpAward` (`@TenantId`) and `XpAwardRepository` (`existsByDedupeKey`, `totalPoints()`).
  - `Progress`: the award rules. `numberConnected` (50, key `number:<id>`), `botLive` (50, `bot-live:<flowId>`), `firstMessage` (20), `messagesMilestone` and `runsMilestone` (half the count, at most 200, keyed like 014's items). Each needs a running transaction (`MANDATORY`), so XP lands or rolls back with the work that earned it.
  - `ProgressDto` and `ProgressController`: `GET /api/progress` → `{ xp, stage: { name, floor, next } }`. Badges, streak and checklist come with slices 2 and 3.
- **Where XP is awarded:** next to 014's items, in the same transaction. `ActivityEvents` for a number connected, the first message and both kinds of milestone; `PublishService` for a bot going live (once per bot, however often it's republished).
- **Frontend (`dashboard/`):** `LevelCard` (`section[hatch-level-card]`): the bird, "Your nest", the stage name, the XP, a bar (`role="progressbar"`) and "100 XP to Chick" or "Fully grown". `ActivityService.progress()` and the `Progress` model. Shown above the quick numbers, only when the feed has items, and left out if it fails to load, as the numbers are.
- **Differs from the plan:**
  - The card says "50 XP" on the right and "100 XP to Chick" under the bar, not "120 / 150 XP to Chick". It's two short facts instead of one fraction to work out.
  - Poses: Egg is the egg, Chick the cracked egg, Fledgling and Bird the hatched bird. There's no art yet for a grown bird with wings, so Bird looks like Fledgling for now.

### XP taken out (2026-12-12)

After seeing slice 1 on staging, Ahmad asked for XP to go. All of slice 1 was removed:

- platform-service: the `progress/` package and `ProgressTests` are deleted, and `ActivityEvents` and `PublishService` are back as 014 left them. `GET /api/progress` answers 404 until slice 2 brings it back for badges.
- `V8__xp_awards.sql` stays, because it had already run on staging and Flyway refuses an applied migration that's gone. `V9__drop_xp_awards.sql` drops the table.
- Frontend: `LevelCard` and the `Progress` model are deleted, and the dashboard is back as 014 left it.
- The levels went with XP: the stages were worked out from XP, so without it there's nothing for them to measure.

### Slice 2: Badges and the checklist (2026-12-12)

- **`V10__badges.sql`:** `badges` (`badge`, `earned_at`, `UNIQUE (workspace_id, badge)`), then the backfill (below).
- **`progress/` in platform-service:**
  - `Badge`: the seven badges, in the order the dashboard shows them. `WEEK_STREAK` comes with slice 3.
  - `EarnedBadge` (`@TenantId`) and `EarnedBadgeRepository` (`existsByBadge`).
  - `ProgressService.award(badge, at)` (named `Progress` until the closing review): needs a running transaction (`MANDATORY`), does nothing for a badge already earned, and writes a `BADGE_EARNED` feed item (`ActivityService.badgeEarned`, key `badge:<name>`). `ProgressService.read()`: every badge with `earnedAt` or null, and the checklist, which is five of the badges (`CHECKLIST`).
  - `ProgressController`: `GET /api/progress` → `{ badges: [{ badge, earnedAt }], checklist: [{ step, done }] }`.
- **Where badges are earned:** `ActivityEvents` (a number connected; the first message; the 100th; a bot's first finished chat) and `PublishService` (a bot's version 1). They're cheap checks on what 014 already counts, so most events don't query `badges` at all.
- **`message.send` listener:** queue `platform-service.message.send` with a `.dlq`. `ActivityEvents.messageSent` keeps only `sender = AGENT` and maps `text` to `FIRST_INBOX_REPLY` and `template` to `FIRST_TEMPLATE_SENT`. No `processed_events` row: a badge is earned once anyway, so a second delivery does nothing.
- **Feed:** `BADGE_EARNED` items (`details.badge`). A badge shares its moment with what earned it, so `findNewest` sorts badges above it on a tie, which keeps the order stable between reloads.
- **Backfill, in `V10`, not on first read** (decisions.md, 2026-12-12): badges for what platform-service can prove: `FIRST_BOT_LIVE` from `flow_versions`, `FIRST_MESSAGE` from the feed item or `activity_counts`, `NUMBER_CONNECTED` from the feed item or, failing that, the first message (one can only arrive through a connected number, and numbers connected before 014 left no item), `FIRST_BOT_CHAT` from `activity_counts`, `HUNDRED_MESSAGES` from the 100 milestone. Backfilled badges get no feed items: they're history, not news. Replies and templates from the inbox are inbox-service's history, so those two are earned from now on.
- **Frontend (`dashboard/`):** the page is now a grid: the numbers and feed on the left (760px), a 320px rail on the right that moves above the feed under 1240px. `ChecklistPanel` ("Getting started", "3 of 5 done", a yolk bar with `role="progressbar"`, robin ticks, steps still to do link to Settings, Flows or the Inbox; gone once all five are done). `BadgeShelf` (one row per badge: earned ones on yolk-soft with "Earned Dec 12", the rest grey with how to earn them). Labels and rows are plain functions in `progress-display.ts`; the panels share `_panel.scss`. The feed says "You earned the First reply badge 🏅" as a milestone. `ActivityService.progress()` and the `Progress` model.
- **Differs from the plan:** the backfill (the plan said none); badges are a list, not a grid, because two per row in the rail wrapped every hint onto four lines.

### Slices 3 and 4 dropped (2026-12-12)

After slice 2, Ahmad called it: "enough gamification". Streaks (`team_actions`, the streak in `GET /api/progress`, `WEEK_STREAK`) and the badge in the publish celebration (the publish response's `earned`) were never built. Nothing to undo: slice 2 had added neither. The plan above keeps them crossed out for the report.

### What 015 leaves behind

- platform-service: `progress/` (`Badge`, `EarnedBadge`, `EarnedBadgeRepository`, `ProgressService`, `ProgressDto`, `ProgressController`), the `message.send` listener, `BADGE_EARNED` feed items, `V10` (`V8` and `V9` are XP's leftovers: created, then dropped).
- frontend: `ChecklistPanel` with a `ChecklistStepView` (`li[hatch-checklist-step]`) per step, `BadgeShelf`, `progress-display.ts`, `_panel.scss`, the dashboard's rail, the badge sentence.

### Closing review (2026-12-12)

The principles reviewer found 7 things; 6 are fixed:

- The dashboard's rail had an `@if` inside an `@if`. The rail is now always there with two sibling blocks (`checklist()`, `progress()`), and `.rail:empty` hides it until progress loads.
- The checklist had `@if`s inside its `@for`, so each step is now `ChecklistStepView`.
- `badgeTitle` takes a `BadgeName` instead of casting a string.
- `Progress` became `ProgressService`, like `ActivityService` and `PublishService`; in TypeScript `Progress` is the response shape.
- `HUNDRED` became `HUNDRED_MESSAGES`, and the first message's two steps moved into `firstMessage(event)`.
- **Not fixed:** the table is `badges` while the entity is `EarnedBadge`. Renaming it means changing `V10`, which has already run on staging, and Flyway refuses a changed migration. A rename migration isn't worth it for a name.

## Problems faced

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

### 2026-12-12: XP removed after its first slice
**Problem:** slice 1 shipped XP and the egg → bird levels to staging, and then Ahmad asked for XP to be removed.
**Why:** a change of mind about the product after seeing it, not a bug. Levels were built on XP, so they went too.
**What we did:** we removed the code and the card, and dropped the table with a new migration (V9) instead of deleting V8, because V8 had already run on staging. We also learned that `mvnw clean` can fail when OneDrive locks a folder in `target/`. Stale classes and surefire reports from the deleted tests then stay in `target/`, so we deleted them by hand before trusting the test count.

### 2026-12-12: Badges land on the same moment as what earned them
**Problem:** after the first badges, the feed tests failed: a publish and its "First bot live" badge have the same `occurred_at`, so which came first in the feed was up to Postgres, and could change between reloads.
**Why:** `findNewest` only sorted by time, and 014 never had two items for one moment.
**What we did:** a tie puts the badge first (`case when a.kind = BADGE_EARNED`), so it sits above what earned it. The feed tests now expect the badge there.

### 2026-12-12: A pending request kept the dashboard tests waiting
**Problem:** after adding `/api/progress`, all 13 older dashboard tests timed out after 5 s.
**Why:** an unanswered `httpResource` request keeps the component unstable, so `fixture.whenStable()` never settles.
**What we did:** `openWith` answers it in every test, with a 500 when the test isn't about progress, so the side panels stay out of the older tests.

## Bugs fixed

Log these as they happen, newest last. `/bugfix` adds them for you.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

## Testing

What the automated tests cover, how to run them, and what's checked by hand.

**Slice 1** (since removed, see Implementation notes):

- **`ProgressTests`** (platform-service, 8):
  - A new workspace is an egg with 0 XP and 150 to go.
  - A bot's first publish earns 50, and turning it off and on again earns nothing more.
  - A number connected twice earns once, and a second number earns again.
  - The first message and the tenth both earn XP.
  - The stage thresholds, no next stage once grown, and milestone XP capped at 200.
- **`dashboard-page.spec.ts`** (frontend, +4):
  - The stage, the XP, "330 XP to Fledgling" and the bar at 27%.
  - The cracked egg for a chick.
  - "Fully grown" with a full bar.
  - No card for a quiet nest, nor when progress fails to load.
- **Results:** platform 157, frontend 273, all pass. `ng build` passes with the bundle warning (537.40 kB of 500).
- **Staging (by hand, 2026-12-12):**
  - The workspace started at 0 XP (no backfill, as planned).
  - Publishing a new "XP Check Bot" gave 50. Turning it off and on gave nothing more, and it's off again.
  - The dashboard shows the egg, 50 XP, the bar and "100 XP to Chick" above the numbers.

## Decisions

Links to entries in `claude-kit/decisions.md`.

- 2026-12-12: No XP and no levels.
- 2026-12-12: Badges for the past come from what platform-service can prove, in a migration.

**Slice 2:**

- **`ProgressTests`** (platform-service, 7): a new workspace has every badge still to earn and nothing ticked; a number and a first message tick their two steps; an inbox reply and an inbox template each earn their badge; a bot's message earns nothing; a badge earned twice gives one feed item; another workspace's badges stay out. **`ActivityFeedTests`**: the "First bot live" badge sits above the publish that earned it; the other feed tests expect the badge items now there.
- **`dashboard-page.spec.ts`** (frontend, +4): the badge sentence as a milestone; the checklist with "2 of 5 done", the bar and links for what's left; no checklist once it's done; earned badges with the day and the rest with their hints.
- **Results:** platform 157, frontend 276, all pass, before and after the closing review. `ng build` passes with the bundle warning (543 kB of 500).
- **Staging (by hand, 2026-12-12):** V10 ran and gave Ahmad's workspace four badges (number connected, first bot live, first message, first bot chat). The queue has its consumer. The dashboard shows "3 of 5 done" and "4 of 7 earned", in light and dark. **Not yet checked:** a reply and a template from the inbox earning their badges on staging (covered by `ProgressTests`; left to Ahmad, since it sends real messages).

## Follow-ups

Things we noticed but left for later.

- ~~**Art for each stage**~~: no stages any more.
- The test bot "XP Check Bot" is still in staging's workspace (off). There's no delete for bots yet.
- **The reply and template badges aren't checked on staging yet:** `ProgressTests` covers them, but nobody has replied or sent a template from the inbox since the deploy.
- **The empty state and the checklist overlap** for a brand-new workspace: "Your nest is quiet" with Connect a number and Hatch a new bot, next to the checklist saying the same. Fine for now; folding the empty state into the checklist would tidy it.
- ~~**Bundle size:** 543 kB against the 500 kB budget.~~ Done 2026-12-12: routes are lazy-loaded, 313 kB.
- ~~Streaks, `WEEK_STREAK`, the badge in the publish celebration, a workspace time zone for "days"~~: dropped with slices 3 and 4.

# 007 Template sync: technical

> **Status:** done · **Services:** whatsapp-connector, frontend, meta-simulator · **Started:** 2026-12-09 · **Done:** 2026-12-12
> Business side: [product.md](product.md)

## Summary

whatsapp-connector reads each connected WhatsApp Business Account's message templates from the Graph API (`GET /{waba-id}/message_templates`, paged) and keeps a workspace-scoped copy in a new `templates` table, on demand ("Sync now") and right after a number is connected. Meta's `message_template_status_update` webhooks keep each template's status current without a sync. The frontend's Templates page, a placeholder until now, lists them with their status and a phone-style preview. The Meta simulator learns to list templates and to approve, reject or pause them from its page, sending the status webhooks, so all of it can be checked on staging. Sending a template is the next feature (008), which completes milestone 3.

## Plan

### Approach

**Whose templates.** Templates belong to a WhatsApp Business Account (WABA), not to a number. A workspace sees the templates of every WABA it has a connected number from (`whatsapp_accounts.waba_id`). If two workspaces connect different numbers of the same WABA, each keeps its own copy: rows are workspace-scoped through `@TenantId` like everything else.

**Sync.** `POST /api/templates/sync` syncs every WABA of the current workspace, one at a time:

1. Pick the access token of that WABA's most recently connected number (`AccessTokens`).
2. Read every page from Meta (`limit=100`, following `paging.cursors.after` while `paging.next` is there), outside any transaction, as the connect flow does: a slow Meta never holds a database connection.
3. In one transaction: insert templates that are new, update the ones that changed, delete the ones Meta no longer lists (deleted in WhatsApp Manager). Matched by Meta's template ID.
4. Answer with counts (`added`, `updated`, `removed`), which the page shows ("2 new, 1 updated"). Syncing twice in a row answers zeros.

A WABA that fails (expired token, Meta down) fails the request with Meta's reason. WABAs synced before it stay synced.

**What's stored.** Name, language, category and status as columns. `components` (header, body, footer, buttons) as Meta's own JSON, in a JSONB column. Meta's component model has many variants (media headers, URL and phone buttons, OTP, carousels), and 008 needs the exact components to build a send. Storing Meta's JSON keeps every variant without a column for each. The API maps it to a flat, typed DTO for the page (header, body, footer, buttons), and passes on what it doesn't know as "can't be previewed yet".

**Statuses.** Kept as Meta's words (`APPROVED`, `PENDING`, `REJECTED`, `PAUSED`, `DISABLED`, and others), not an enum, so a status Meta adds later doesn't break sync. The page knows the common ones and shows the rest in grey. `rejected_reason` is stored too (`PROMOTIONAL`, `INVALID_FORMAT`…), and the page turns it into a sentence.

**Status webhooks (slice 2).** Meta sends `message_template_status_update` with the WABA ID in `entry[].id` and the template's ID, name, language, `event` and `reason` in the value. The webhook already receives every field and reads only `messages[]` and `statuses[]`. It now also routes by `changes[].field`:

- The workspaces that own the WABA come from `findWorkspaceIdsByWabaIdAcrossWorkspaces`, a second native cross-workspace read next to `NumberOwners`', named as the principles ask (decisions.md, 2026-12-05).
- In each of those workspaces' scope, the template's status and reason are set. `REINSTATED` means approved again; `FLAGGED` is about quality, which we don't show yet, so it's logged and skipped.
- A template Hatch hasn't synced yet is logged and skipped: the next sync brings it in with its components.
- Statuses can go any way (approved → paused → approved), so unlike message ticks there's no forward-only rule on the status itself. Instead, each change carries Meta's time (`entry[].time`), and a change older than the last one applied is ignored. A duplicate has the same time, so it sets the same status again.

**Sync after connecting (slice 2).** Connecting a number syncs its WABA straight after the account is saved. A failed sync is logged, never thrown: the number is connected either way, and "Sync now" is there.

**The page.** `templates/` in the frontend replaces the `ComingSoonPage` route: a "Sync now" button, then a card per template. Slice 1 shows name, language, category, status pill and body text. Slice 3 adds the phone-style preview, status filters and the rejection reason in words. Empty states: no number connected (link to Settings), or connected but no templates (pointing to WhatsApp Manager). The list loads when the page opens and after a sync; nothing is pushed live, since the only socket is inbox-service's.

Rejected:

- **Columns for header, body, footer and buttons:** a column or child table per component variant, and 008 would still need Meta's exact structure to send.
- **Syncing on a schedule:** calls to Meta for nothing most of the time; status webhooks cover what changes on its own.
- **Syncing a template the webhook doesn't know, inline:** a webhook that calls Meta can be slow, and Meta retries slow webhooks. The next sync is enough.
- **Templates in platform-service:** CLAUDE.md gives templates to the connector, the only service that talks to Meta, and 008's send goes through it anyway.
- **Pushing template changes live to the page:** a second socket, from the connector, for a page people open now and then.

### Changes per service

| Service | Change |
|---|---|
| whatsapp-connector | `V7__templates.sql`. New `template/` package: `Template` entity, `TemplateRepository`, `TemplateService` (sync, list), `TemplateController`, `TemplateDto`, `TemplateSyncResult`. `MetaGraphClient.listTemplates`. `AccessTokens` gains a lookup by WABA. Slice 2: template status webhooks (`MetaWebhook` reads `field` and `entry[].id`), `findWorkspaceIdsByWabaIdAcrossWorkspaces`, sync after connect. |
| frontend | `templates/`: `TemplatesPage`, `TemplatesService` (`httpResource` for the list, POST for sync), `templates.models.ts`. The route replaces `ComingSoonPage`. Slice 3: `TemplatePreview`, filters, rejection reasons in words. |
| meta-simulator | Seeded templates per business in `application.yml`. `GET /{version}/{waba-id}/message_templates` with Meta's paging. Slice 2: a Templates panel on the page (approve, reject with a reason, pause, submit a new one), sending signed `message_template_status_update` webhooks to subscribed WABAs. |
| gateway | Nothing: `/api/templates/**` already goes to the connector, with login. |
| shared-events, inbox-service | Nothing. No new events. |

### Data

**whatsapp-connector, `V7__templates.sql`:** `templates`, workspace-scoped with `@TenantId`.

- `id` UUID primary key, `workspace_id` (with the usual non-zero check), `waba_id`.
- `meta_template_id`: Meta's ID, `UNIQUE (workspace_id, meta_template_id)`.
- `name`, `language` (`en_US`), `category` (`MARKETING`, `UTILITY`, `AUTHENTICATION`), `status`, `rejected_reason` (null unless rejected).
- `components` JSONB: Meta's `components` array, as Meta sent it.
- `synced_at` (when a sync last wrote the row) and `status_changed_at` (when a webhook last changed its status).

### Events and APIs

**Events:** none. A `template.status.changed` for the activity feed can come with milestone 6.

**REST (whatsapp-connector):**

- `GET /api/templates`: the workspace's templates, by name then language. Each: `id`, `wabaId`, `name`, `language`, `category`, `status`, `rejectedReason`, `header` (`format`, `text`), `body`, `footer`, `buttons` (`type`, `text`), `syncedAt`.
- `POST /api/templates/sync`: 200 with `{ "added": 2, "updated": 1, "removed": 0 }`. Zeros when no number is connected. 400 with Meta's reason when Meta refuses (an expired token), saying to connect the number again with a new token. 502 when Meta can't be reached.

**Meta Graph API:** `GET /{waba-id}/message_templates?fields=id,name,language,status,category,components,rejected_reason&limit=100[&after=<cursor>]` answers `{"data": [...], "paging": {"cursors": {"before", "after"}, "next"}}`, with `next` only when there's another page.

**Meta webhook (slice 2):** `field: "message_template_status_update"`, `entry[].id` the WABA ID, value `{"event", "message_template_id", "message_template_name", "message_template_language", "reason"}`. `message_template_id` comes as a number here and as a string in the Graph API.

### Slices

Each slice runs end to end and can be shown to someone.

1. [x] **See your templates.** **Done 2026-12-10.**
   - The simulator seeds templates for both businesses (approved, pending and rejected ones, with a variable or two, a header, a footer and buttons) and answers `message_templates` with Meta's paging.
   - The connector stores them (`V7`) and serves `GET /api/templates` and `POST /api/templates/sync`.
   - The Templates page shows "Sync now" and a card per template: name, language, category, status pill, body text. Both empty states.
   - **Check on staging:** in Brave, Sync now shows Sunny Side Bakery's templates with the simulator's statuses. A second sync answers "Up to date". Nest Fitness's templates never show in this workspace.
2. [x] **Statuses update themselves.** **Done 2026-12-10.**
   - The simulator page gets a Templates panel per business: approve, reject (with a reason), pause, and submit a new template (pending). Each change sends a signed `message_template_status_update` webhook.
   - The connector routes the webhook by `field`, finds the WABA's workspaces, and sets the status and reason. Connecting a number syncs its WABA straight away.
   - **Check on staging:** reject a template on the simulator; reloading Hatch's Templates shows it rejected with the reason, without a sync. A template submitted on the simulator shows up as pending after a sync, and turns approved by itself once approved there.
3. [x] **A preview you can trust.** Built and checked on staging with the simulator (2026-12-10); checked against real Meta on 2026-12-12 (Testing).
   - A phone-style preview per card: header (text, or "Image" and so on for media), body with each `{{1}}` shown as a chip with its example value, footer, and the buttons.
   - Filters (All, Ready, In review, Rejected), the rejection reason as a sentence, "Synced 5 min ago", and "Fresh from WhatsApp: 2 new, 1 updated" after a sync.
   - **Check on staging:** every seeded template's preview matches what the simulator's page says it contains.
   - **Needs you, one check against real Meta:** with staging pointed back at Meta and a fresh token, Sync now shows the test account's `hello_world` with Meta's status and preview.

### Assumptions

- Templates are created, edited and deleted in Meta's WhatsApp Manager. Hatch only reads them.
- Every language of a template is synced. The same name in two languages is two cards, as in Meta.
- A workspace sees the templates of every WABA it has a number from. Disconnecting a number isn't built; when it is, it removes that WABA's templates if no other number of the workspace uses it.
- No background schedule: sync on request, sync after connect, and status webhooks.
- Template quality updates (`message_template_quality_update`) and Meta's category changes are ignored for now.
- The status webhook needs `message_template_status_update` ticked in the Meta app's webhook fields. The simulator always sends it.

### Risks

- **JSONB with Jackson 3:** Spring Boot 4 uses Jackson 3, and Hibernate's JSON mapping may still expect Jackson 2. If it doesn't map, `components` is mapped as a `String` holding the JSON (still a JSONB column), parsed by the connector's own `JsonMapper`. Decide in slice 1.
- **Meta's template variety:** real templates can carry components the simulator never produces (carousels, OTP buttons, limited-time offers). The DTO maps what it knows and marks the rest, rather than failing the sync. Slice 3's real Meta check is the safety net.
- **The silent webhook field:** like `messages` in 004, Meta sends nothing unless `message_template_status_update` is ticked in the app, and nothing says so.
- **Simulator drift:** shapes follow Meta's documented samples, as in 006. One check against real Meta before the feature is done.
- **A sync that half works:** with several WABAs, one failing leaves the earlier ones synced. Fine for one WABA per workspace, which is every case so far.

## Implementation notes

**Slice 1 (2026-12-10).**

- **Simulator:**
  - Each business in `application.yml` has a `templates` list (`business/Template`).
    - Sunny Side Bakery has five: `hello_world`, `order_ready` in `en_US` and `es`, `weekend_offer` (PENDING, IMAGE header, URL button) and `free_bread` (REJECTED, `PROMOTIONAL`).
    - Nest Fitness has two: `hello_world` and `class_reminder` (with a PHONE_NUMBER button).
  - `GET /{version}/{waba-id}/message_templates` checks the token and the WABA the same way `phone_numbers` does.
  - `MessageTemplates.page` cuts one page out of the list. `limit` defaults to 25. Cursors are opaque base64 strings. `next` is sent only when another page follows, as Meta does.
- **Connector, reading from Meta:**
  - `MetaGraphClient.listTemplates` asks for 100 a page and passes `after` back.
  - It stops only when `paging.next` is missing, because Meta can answer fewer than the limit on any page.
  - `MetaTemplate.components` stays a `JsonNode`, so nothing Meta sends is lost.
- **Connector, which token:**
  - `AccessTokens.byBusinessAccount()` gives one token per WABA.
  - With several numbers on one WABA, the most recently connected number's token is used.
- **Connector, the sync (`TemplateService.syncAll`):**
  - For each WABA, it reads every page from Meta outside any transaction, then stores them in one `TransactionTemplate`.
  - Templates are matched by Meta's template ID: new ones are added, changed ones updated, and the ones Meta no longer lists are deleted.
  - An update is counted only when something really changed. Components are compared as JSON trees, because Postgres hands JSONB back normalised (keys reordered, spaces dropped), so the stored text never equals Meta's.
  - A 4xx from Meta becomes `TemplateSyncRefusedException`. The answer was a 400: "Meta wouldn't share your templates: …", with advice to reconnect with a new token. **Changed 2026-12-12** (Bugs fixed): the sync now answers 200 with a `refused` list, one entry per business account Meta refused, and the page names each by its number.
  - Meta's `rejected_reason` "NONE" is stored as null.
- **Connector, listing:** `TemplateDto` flattens the stored components into header, body, footer and buttons through `TemplateComponent`, which ignores fields it doesn't know.
- **Not mapped yet:** V7 has `status_changed_at`, but the entity doesn't map it. Slice 2's status webhook sets it (mapped since slice 2).
- **The JSONB risk is closed:**
  - `@JdbcTypeCode(SqlTypes.JSON)` on a `String` field works with Hibernate 7 and Jackson 3.
  - Hibernate passes a `String` through as it is, so no JSON format mapper is involved. Parsing is done by the connector's own `JsonMapper`.
- **Frontend (`templates/`):**
  - `TemplatesPage` and `TemplatesService`. The page also loads `WhatsAppAccountsService` to choose between its two empty states: "Connect a number first" with a link to Settings, or "No templates here yet" with Sync now.
  - After a sync it says "Synced: 5 new." or "All up to date".
  - Status pills: Approved in robin, In review in yolk, Rejected in ember, anything else grey.
  - The body shows as a chat bubble.

**Slice 2 (2026-12-10).**

- **Simulator, templates that change:**
  - `template/Templates` holds each business's templates in memory, seeded from `application.yml`. A restart resets them, like the subscriptions. Submitted templates get IDs from `1240000000009001` up.
  - The Graph API's `message_templates` now lists from `Templates`, so a review shows up in Hatch's next sync too.
  - `TemplateReviews.review` approves, rejects or pauses a template, then sends the webhook through `WebhookSender`, as the phone does. A rejection needs a reason. Anything else sends `reason: "NONE"`.
  - `TemplateReviews.submit` checks the name the way Meta does (lowercase letters, digits and underscores) and the category, then adds the template as PENDING.
  - `WebhookPayload.templateStatus` builds Meta's shape: the entry's `id` is the WABA, the entry has a `time`, the field is `message_template_status_update`, and `message_template_id` is a number. `Change.value` is now a sealed `ChangeValue`: either the messages' `Value` or `TemplateStatus`.
  - `Delivery.wamid` became `subject`, which holds a wamid or a template ID.
- **Simulator, the page:**
  - A Templates section with a card per business. Each template has Approve, Pause, a reason list and Reject. The button for the status it already has is off, because Meta only reports changes.
  - Each template shows the result of the latest webhook about it.
  - A "Submit a template" form sits under the cards, outside what the 2-second poll redraws, so typing isn't lost.
  - New page API: `POST /sim/api/templates/{id}/review` and `POST /sim/api/templates`, JSON only like the others.
- **Connector, the webhook:**
  - `MetaWebhook` now reads `entry[].id` and `entry[].time`. For `field == "message_template_status_update"` it builds a `TemplateStatusUpdate`:
    - `REINSTATED` becomes `APPROVED`
    - the reason is kept only for a rejection, and `NONE` becomes null
  - The log line is now `Verified webhook: N messages, M statuses, K template statuses`.
- **Connector, applying it (`TemplateStatuses`):**
  - `FLAGGED` is skipped: it's a quality warning, and the template can still be sent.
  - It finds the workspaces from `NumberOwners.workspacesOfBusinessAccount`, which uses the native `findWorkspaceIdsByWabaIdAcrossWorkspaces`. Then, for each workspace, it opens `WorkspaceScope` and a transaction.
  - A template not synced yet is skipped and logged. A WABA no workspace has a number from is dropped with a warning. Meta gets a 200 either way.
  - `Template.changeStatus` ignores a change older than `status_changed_at`.
  - A sync sets the status but not `status_changed_at`, because the Graph API doesn't say when the status changed.
- **Connector, syncing after connect:**
  - `WhatsAppAccountService` publishes a Spring event, `NumberConnected(wabaId)`, with no token in it. That keeps `account` from depending on `template`, which already depends on `account`.
  - `TemplateService.syncNewlyConnected` runs inside the connect request, so it is already in the right workspace.
  - Meta refusing or not answering is logged as a warning, and the number stays connected.

### Slice 3: a preview you can trust (2026-12-10)

- **whatsapp-connector:** `TemplateComponent` now reads Meta's `example` (`header_text`, `body_text`) and a button's `url` and `phone_number`, all already in the stored JSON, so no migration and no new sync. `TemplateDto` adds `header.example` (the first `header_text`), `bodyExamples` (the first `body_text` list, in `{{1}}`, `{{2}}` order) and its own `Button(type, text, url, phoneNumber)`, so the page gets camelCase rather than Meta's `phone_number`.
- **Frontend:**
  - `template-display.ts`, plain functions: `previewParts` splits a text into plain runs and variables filled from their examples (a variable with no example shows as written, `{{1}}`); `headerParts` and `mediaLabel` ("Image", "Video"…) for the header; `previewButton` gives each button an icon and a tooltip saying where it goes; `rejectionSentence` turns Meta's reasons into a sentence; `matchesFilter` and `TEMPLATE_FILTERS`; `lastSyncedAt`.
  - `TemplatePreview`: the message as an incoming bubble (media placeholder, bold header, body with yolk chips for the examples, footer), with the buttons under it.
  - `TemplateCard` (`li[hatch-template-card]`): name, status pill, language and category, the rejection sentence, the preview. The status labels and tones moved into it from the page. This also flattens the page's template, which nested control flow three levels deep (the follow-up 010 logged).
  - `TemplatesPage`: filters All, Ready (approved), In review (pending), Rejected, each with its count; paused and disabled templates only show under All. "Synced 5 min ago" beside Sync now, from the newest `syncedAt`, on a one-minute clock like the inbox's (it reuses the inbox's `timeAgo`). The sync summary now reads "Fresh from WhatsApp: 2 new, 1 updated."
- **Real Meta's samples have no examples:** the Jasper's Market templates synced from the real test account in slice 1 carry no `example` in the list answer, so their previews show `{{1}}` as written. That's the fallback working, not a gap; the real-Meta check will show whether Meta returns examples for a business's own templates.

## Problems faced

Log these as they happen, newest last. A problem is anything that cost real time: a confusing API, a wrong assumption, a tooling fight.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

### 2026-12-10: Another user's nginx took the simulator's ports

**Problem:**

- Redeploying the simulator for slice 1 rebuilt the image fine, and the app container started.
- Caddy didn't start: `rootlessport listen tcp 0.0.0.0:80: bind: address already in use`.
- `https://92-204-167-137.sslip.io` now answers from an nginx that isn't ours, on both 80 and 443.

**Why:**

- Another user on the shared server runs that nginx. `ss` won't show its process to our user, and none of our processes hold the ports.
- `start.sh` builds first, then removes and recreates our containers. In that gap of a few seconds, their nginx, probably retrying while ours held the ports, took 80 and 443.
- Staging's `META_GRAPH_URL` still points at that address, so until this is fixed, staging's calls "to Meta" reach that nginx. They carry only the simulator's fake tokens.

**What we did:**

- Left their service alone, as the server's rules say.
- Moved the simulator to the staging server (decisions.md, 2026-12-10):
  - It runs as its own compose project, `infra/simulator`, now without a Caddy of its own.
  - Staging's Caddy serves it at `sim.62-83-135-66.sslip.io` over a `hatch-simulator` network.
  - Staging's `META_GRAPH_URL` and `META_APP_SECRET` now point at it. The old `.env` is kept on the server as `~/hatch/.env.before-simulator-move`.
- Stopped our `meta-simulator` project on the shared server. Its files are still in `~/meta-simulator/` there.
- Lesson: on a shared server, ports 80 and 443 aren't ours between a stop and a start, even a few seconds apart.

### 2026-12-10: Docker Desktop not running for the connector's tests
**Problem:** slice 3's first `mvnw verify` couldn't reach the Docker API (`npipe:////./pipe/dockerDesktopLinuxEngine`), the third time on this machine today (010 had it twice).
**Why:** Docker Desktop stops between sessions.
**What we did:** started it, waited for `docker info`, re-ran. Check `docker info` before a verify.

### 2026-12-10: One refused business account hides the rest of a sync
**Problem:** on staging, Sync now answered "Meta wouldn't share your templates: Invalid OAuth access token". The workspace still has a number connected with a real Meta token from slice 1, and staging now talks to the simulator, which rejects it.
**Why:** the sync goes account by account. The simulator's account synced (`spring_menu`'s `synced_at` moved), but the refused one fails the whole request, so the page shows the error and no "Fresh from WhatsApp" summary.
**What we did:** nothing in this slice: the error is right, and the page's "Synced just now" after a reload shows the rest went through. Logged as a follow-up, then fixed on 2026-12-12 after the real-Meta check hit it too (Bugs fixed).

## Bugs fixed

Log these as they happen, newest last. `/bugfix` adds them for you.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

### 2026-12-12: one refused business account failed the whole sync
**Symptom:** found in the real-Meta check (Testing). With staging on real Meta, Sync now showed only "Meta wouldn't share your templates: Malformed access token", although Meta shared the test account's templates fine. The refusal was for the simulator's Sunny Side Bakery account, still connected in the same workspace, and the message didn't say which account it meant.
**Cause:** `TemplateService.syncAll` let the first `TemplateSyncRefusedException` escape, and `ApiExceptionHandler` answered 400 for the whole request. Accounts after the refused one were never tried, and what the accounts before it brought in was synced but not reported.
**Fix:** `syncAll` syncs each account through `syncOrSayWhyNot`, which turns a refusal into a `RefusedBusinessAccount` (WABA ID and Meta's reason) on the `TemplateSyncResult`, so the sync always answers 200 with the counts and a `refused` list. The 400 handler is gone, and the exception is package-private again. Meta not answering at all still fails the whole sync with 502. The Templates page shows one alert per refused account, naming it by its number as Settings does ("+1 555-010-0001 (Sunny Side Bakery)"), and drops "All up to date" when nothing changed but an account was refused.
**Test:** `TemplateTests.keepsSyncingTheOtherAccountsWhenMetaRefusesOne` (failed with 400 before the fix), `saysWhichAccountMetaRefusedAndWhy` (replaces `explainsWhatToDoWhenMetaRefusesTheToken`), `refusesNothingWhenMetaSharesEveryAccount`; `templates-page.spec.ts`: 'names the number Meta refused, and why, next to what the other accounts brought in' and 'never says all is up to date when Meta refused the only account'. whatsapp-connector 80, frontend 240, all passing. On staging (simulator), Sync now synced Sunny Side Bakery's 5 templates and named "+1 555-167-6622 (Test Number)", the simulator refusing Meta's real token.

### 2026-12-12: a late status webhook could undo the status a sync had just brought in
**Symptom:** found in 007's closing review, not seen on staging. A template rejected, then approved on appeal: if Sync now shows it approved and Meta's older "rejected" webhook arrives after that, the template goes back to Rejected.
**Cause:** `Template.changeStatus` ignores a webhook older than `status_changed_at`, but only webhooks set that time. A sync changed the status and left `status_changed_at` alone (null for a template no webhook had touched), so any late webhook won.
**Fix:** `Template.syncedFrom` sets `status_changed_at` to the sync's time when the sync changes the status. A webhook Meta sent before the sync is older news and is ignored; one sent after still applies.
**Test:** `TemplateStatusChangeTests`: `ignoresAWebhookOlderThanTheSyncThatChangedTheStatus` (failed before the fix), `appliesAWebhookNewerThanTheSync`, `appliesAWebhookWhenTheSyncDidNotChangeTheStatus`.

## Testing

**Automated, slice 1:**

- meta-simulator `GraphApiTests` (3 new): lists every template of the business account like Meta, pages with cursors like Meta, refuses another business's WABA.
- whatsapp-connector `TemplateTests` (10). The fake Meta answers 2 templates a page, so every sync of 3 or more follows the paging. The tests:
  - a sync adds every template
  - a template is listed flattened
  - "NONE" shows no rejection reason, and a rejected template keeps Meta's reason
  - syncing again changes nothing
  - changed templates are updated and deleted ones removed
  - a changed body counts as an update
  - another workspace's templates never show
  - a sync without a number changes nothing
  - an expired token explains what to do
- frontend `templates-page.spec` (6): both empty states, cards with status and body, a sync that says what changed, "All up to date", and Meta's refusal shown.
- Totals at the end of slice 1: gateway 21, platform 19, connector 54, engine 1, inbox 33, simulator 32, frontend 70.

**By hand on staging, slice 1 (2026-12-10, Brave, simulator on the staging server):**

- First Sync now: the connector logged `Synced 5 templates of WhatsApp Business Account 102030405060701: … added=5, updated=0, removed=0`.
- The `templates` table then held the bakery's five, all in the workspace that connected it:
  - free_bread: REJECTED, with `PROMOTIONAL`
  - hello_world, order_ready (en_US and es): APPROVED, no reason
  - weekend_offer: PENDING
  - Each with all its components.
- Second Sync now: `added=0, updated=0, removed=0`. Comparing components as JSON held up against Postgres's normalised JSONB, so nothing was counted as updated.
- In Brave: the first sync said "Synced: 5 new." and showed the five cards with the right status pills (Approved, In review, Rejected). The second said "All up to date".
- Nest Fitness isn't connected in any workspace on staging, so the "another workspace" case rests on `neverShowsAnotherWorkspacesTemplates`.

**Automated, slice 2:**

- meta-simulator `TemplateReviewTests` (7):
  - a rejection reaches Hatch shaped like Meta's: entry `id` and `time`, the field, a numeric template ID, the name, the language and the reason
  - the Graph API lists a reviewed template with its new status
  - anything but a rejection sends `NONE` as the reason
  - a rejection without a reason is refused
  - a review for a business that hasn't subscribed is logged "Not sent"
  - a submitted template is listed as PENDING
  - a name Meta would refuse is refused
- whatsapp-connector `TemplateStatusTests` (8), sending signed webhooks:
  - a rejection is stored with Meta's reason
  - an approval clears the reason
  - REINSTATED shows as approved
  - FLAGGED leaves the template approved
  - a status older than the one shown is ignored
  - every workspace with a number from the WABA is updated
  - a template not synced yet is left to the next sync
  - an unknown WABA is dropped
- whatsapp-connector `TemplateTests` (2 new): connecting a number brings in its templates, and the number still connects when Meta refuses its templates.
- Totals at the end of slice 2: connector 64, simulator 39. The other modules weren't changed.

**By hand on staging, slice 2 (2026-12-10, Brave; times are UTC):**

- 23:28:06: Ahmad reconnected Sunny Side Bakery in Settings, which was needed after the simulator restart. The same request synced its 5 templates (`added=0, updated=0, removed=0`), without Sync now.
- 23:28:41: he rejected `weekend_offer` on the simulator with INCORRECT_CATEGORY.
  - The connector logged `Verified webhook: 0 messages, 0 statuses, 1 template statuses` and `Template weekend_offer (1240000000000104) is now REJECTED`.
  - The row now held REJECTED, INCORRECT_CATEGORY and `status_changed_at` 23:28:40. `synced_at` was unchanged, so no sync had run.
- 23:29:51: after he submitted `spring_menu` on the simulator, Sync now added it (`added=1`).
- 23:30:05: he approved `spring_menu` on the simulator. The connector logged `is now APPROVED`, and the row was APPROVED with no reason.
- In Brave, after a reload and without a sync, Hatch's Templates page showed `weekend_offer` as Rejected with its reason and `spring_menu` as Approved.
- The FLAGGED skip was added after this check. It reached staging with 009's deploy, and the templates came through that deploy intact.

- **Slice 3:** whatsapp-connector 65 (64 + `TemplateTests.listsEachVariablesExampleAndWhereEachButtonGoes`: a header example, two body examples in order, a URL and a phone button; and the flattened-template test now checks `bodyExamples` and no header example). Frontend 179 (162 + 12 in `template-display.spec.ts`: examples in order, a variable with no example, no text, a text header with its example, a media header, link and phone hints, a quick reply's hint, a rejection sentence, an unknown or missing reason, nothing when not rejected, the filters' statuses, the newest sync time; + 5 in `templates-page.spec.ts`: a preview with the media header, a chip and a link's tooltip, the rejection sentence, filters with counts, nothing in a filter, "Synced 5 min ago"; the summary test now expects "Fresh from WhatsApp: 1 new."). `ng build` clean.
- **Slice 3 by hand on staging** (2026-12-10, Brave): every simulator template's preview matched its seed. `order_ready` (en_US) has the header "Your order is ready", "Hi Robin, your order #1042 is ready…" with Robin and #1042 as chips, the footer, and two quick replies; the `es` one has its body with the same chips. `weekend_offer` shows the Image placeholder, "20%" as a chip and the See the menu link button. `hello_world` has its header and footer, and `free_bread` its body. The filters read All 11, Ready 9, In review 0, Rejected 2; Rejected showed `free_bread` ("It reads like marketing…") and `weekend_offer` ("Its category doesn't fit what it says", from slice 2's check). "Synced 4 h ago" became "Synced just now" after a sync and a reload. Dark mode looked right.
  - Not seen by hand: "Fresh from WhatsApp: …", because this workspace's sync fails on the real-Meta number (Problems faced); the spec covers it.
- **Slice 3 against real Meta** (2026-12-12, with 008's slice 4). Staging was pointed at real Meta for it (in `~/hatch/.env`, Meta's `META_APP_SECRET` active and the simulator's two lines commented out; the previous file is `.env.before-meta-check-2`), then back to the simulator the same way (`.env.before-back-to-simulator-2`; the file ended byte-for-byte as before). The test number +1 555-167-6622 was connected again in Settings with a fresh token: the first try got Meta's "Session has expired" for the old one.
  - Connecting synced the test account's 5 templates through Meta's Graph API (no changes since 2026-12-10), and a real webhook from Meta passed the signature check.
  - The Templates page shows Meta's `hello_world` as Approved, en_US, Utility, with Meta's own header "Hello World", body ("Welcome and congratulations!! This message demonstrates…") and footer "WhatsApp Business Platform sample message". The `jaspers_market_*` templates show too, the image one with its "Image" header and the carousel with its button.
  - **Sync now failed**, with "Meta wouldn't share your templates: Malformed access token". Meta refused the simulator's Sunny Side Bakery account (WABA 102030405060701), whose made-up token went to real Meta, and the whole sync failed with it. That was 007's follow-up, now seen for real, and is fixed (Bugs fixed, 2026-12-12). Meta's own account had synced fine at connect, through the same `sync` method.

- **The real-Meta check answered slice 3's open question:** the `jaspers_market_*` templates still show `{{1}}` as written, so Meta's list answer carries no `example` for them. The fallback is what a real business sees for a template created without examples.
- **Closing review (2026-12-12):** the principles reviewer found 3 must-fixes and about 30 nits across 007 and 008. Fixed: the inbox picker's labels, hints and "Needs a file" moved from its HTML into the class; the simulator's `Phone` has one `receive…` method per kind of message and `ChatMessage` named factories, in place of runs of `null, false, List.of()`; `TemplateSync` split out of `TemplateService`; one `TemplateComponent.find` and `allOf` instead of copies in `SendableTemplates`, `TemplateDto` and the service; `APPROVED` and `NONE` once, on `Template`; `MetaGraphClient.postMessage` for the three sends; `OutgoingMessageService.sendTemplate`; `AccessTokens.ofBusinessAccount`; the repository's `getByPhoneNumberId` for `AccessTokens` and `BusinessAccounts`; and a handful of small ones in the Templates page, the preview, the chat bubble and the tests. It also spotted the status bug above. Left as they are, with the reason: `ChatMessage` stays one flat record, because the simulator's page reads it as JSON (`quick_replies`, `list_button`); `MessageSend.type` stays a string, because changing a shared event's field touches every service for a naming gain; `TemplateSyncResult.plus` stays, one shape for a template, an account and the whole sync; the other simulator nits (`Templates`' `AtomicLong` and double scan, `TemplateSend`'s inline statuses) and typing `Template.status` as a union in the frontend wait for the next time those files change.
- **Closing (2026-12-12):** whatsapp-connector 83, meta-simulator 49, frontend 240, all passing. Deployed and checked on staging: the Rejected filter shows `free_bread` highlighted, and the inbox picker shows `order_ready` with its `{{1}}` and `{{2}}` fields, "e.g. Robin" and "e.g. #1042", and Send disabled until both are filled (closed without sending). The simulator's refactor isn't deployed: its server copy restarts empty, and the behaviour is the same (its tests pass). Only by hand: the status webhook against real Meta (the simulator's webhook was checked; Meta's needs `message_template_status_update` ticked in the app and a template whose status changes).

## Decisions

- [2026-12-09: Templates live in the connector, kept as Meta sends them, and synced on request, on connect and by webhook](../../decisions.md)
- [2026-12-10: The Meta simulator moves to the staging server, as its own compose project](../../decisions.md) (Problems faced)

## Follow-ups

- Check the template status webhook against real Meta: tick `message_template_status_update` in the Meta app's webhook fields, then change a template's status in WhatsApp Manager. Easiest once the business is verified.
- Disconnecting a number isn't built. When it is, it should remove that business account's templates if no other number of the workspace uses it (Assumptions).
- Template quality updates (`message_template_quality_update`) and Meta's category changes are ignored.
- A `template.status.changed` event for the activity feed, with milestone 6.


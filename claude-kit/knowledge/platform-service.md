# platform-service

> **Status:** running on staging: users, workspaces, memberships and tenancy (002), flows with drafts, checks, publish and turn off (009), the checks for Ask question, Condition, Set variable and Parse (010), for Send template, Buttons and List (011), for Hand over and Delay (012), and for the Webhook step (013); the activity feed with publish and turn-off, numbers connected, the first message, message and bot milestones, and the quick numbers (014); badges and the checklist (015); team members: invites by link, joining, the team, remove and leave (017), joining only with a confirmed email (018) · **Base package:** `com.hatch.platform` · **Port:** 8081 · **Database:** `platform`
> Loaded automatically when working in `services/platform-service/`. Keep it short and true. Run `/sync-knowledge platform-service` if it drifts from the code.

## What it does

Everything the website needs that isn't chat or WhatsApp itself: user profiles, workspaces and team members, flows as the user designs them, and the gamification layer (badges, the checklist, activity feed; no XP, levels or streaks, decisions.md 2026-12-12). Login itself is Keycloak's job.

## What it owns

- The `platform` database and its Postgres user. No other service's user can connect to it.
- `users`: a local profile per Keycloak user, keyed by Keycloak's user ID (the token's `sub`) and created on first login. No passwords.
- `workspaces` (the tenants) and `workspace_members` (who belongs to which workspace, with a role: `OWNER`, the creator, or `MEMBER`)
- `workspace_invites` (`team/`, 017, `V11`): pending invites, `@TenantId`. The address lower-cased, `token_hash` (hex SHA-256 of the link's token; the token itself is never stored or logged), `invited_by`, `created_at`, `expires_at` (7 days). `UNIQUE (workspace_id, email)`: a new link for the same address replaces the row. Deleted when accepted or revoked.
- `flows` (`flow/`, 009): name, the draft definition (JSONB, `com.hatch.events.flow.FlowDefinition`), `live_version` (null when off), `created_at`, `updated_at`.
- `flow_versions` (`flow/`, 009): published copies that never change: definition, `published_at`, `published_by` (Keycloak `sub`). `UNIQUE (flow_id, version)`.
- Trigger rules: for now the trigger step's keywords, inside the definition. Other kinds come later.
- `activity_items` (`activity/`, 014, `V4`): the dashboard's feed. Kind, `occurred_at`, `actor_keycloak_id` (null when no one did it), `flow_id` (no FK, so an item outlives its bot), `details` (JSONB, `ActivityDetails`), `dedupe_key` with `UNIQUE (workspace_id, dedupe_key)`. Kinds so far: `FLOW_PUBLISHED`, `FLOW_TURNED_OFF`, `NUMBER_CONNECTED`, `FIRST_MESSAGE`, `MESSAGES_MILESTONE`, `RUNS_MILESTONE` (both at 10, 50, 100, 500, then every 1000; a bot's milestone is keyed `runs:<flowId>:<n>`), `MEMBER_JOINED` (017, the joiner as actor, keyed `joined:<inviteId>`, so a rejoin is a second item).
- `activity_counts` (014, `V5`, `version` from `V7`): per workspace per UTC day, `messages_received` and `runs_completed`. Optimistic locking, because the message and run listeners run on separate threads and change the same row. Behind the milestones and, later, the dashboard's numbers.
- `flow_run_counts` (014, `V6`): chats each bot has finished, one row per bot (`UNIQUE (workspace_id, flow_id)`, no FK, like `activity_items`). Behind the bot milestones.
- `processed_events` (014, `V5`): the IDs of events the feed already handled, so a second delivery changes nothing. Not workspace data.
- `badges` (`progress/`, 015, `V10`): one row per badge earned (`UNIQUE (workspace_id, badge)`), each also a `BADGE_EARNED` feed item. `V10` backfilled what platform-service could prove (decisions.md, 2026-12-12). No streaks (dropped, 2026-12-12).

## Talks to

**Listens to** (014, only for the activity feed and later gamification): `account.connected` (`platform-service.account.connected`) and `message.received` (`platform-service.message.received`), each with a `.dlq` and 3 tries (`application.yml`). Listeners run in `WorkspaceScope.run(event.workspaceId(), ...)` (`tenancy/`, as in inbox-service). And `flow.run.completed` (`platform-service.flow.run.completed`, slice 3), for each bot's finished chats. And `message.send` (`platform-service.message.send`, 015): only `sender = AGENT`, for the first reply and first template badges.


**Publishes:** `flow.published` (with the full definition) and `flow.unpublished`, just before the publish or turn-off commits (`PublishService`).

**REST endpoints (planned):**

- `/api/me`: the current user and the workspaces they belong to (personal one first). The first call for a Keycloak user creates them and "`<first name>`'s workspace" with them as owner (`me/MeService`). Later calls refresh their name and email from the token.
- `/internal/memberships?workspace=<id>`: for the gateway only (never routed from outside). 200 with the caller's role in that workspace, or 404.
- `/api/workspaces` (built, 017, `team/TeamController`; the workspace from the gateway-checked `X-Workspace-Id`): `GET /members` (`[{ userId, name, email, role, joinedAt }]`, owner first, then by join date), `GET /invites` (pending, newest first, with `invitedBy` and `expired`), `POST /invites` `{ email }` (owner; 201 `{ invite, token }`, the app builds the link `<origin>/join#<token>`), `DELETE /invites/{id}` (owner, 204), `DELETE /members/{userId}` (204: the owner removes anyone but themselves, a member only themselves, which is leaving; 403, 404, or 409 for the owner).
- `/api/invites` (built, 017, `team/InviteController`, any signed-in user): `POST /lookup` `{ token }` (the invite's workspace, inviter, address and expiry; 404, 410) and `POST /accept` `{ token }` (`{ workspaceId, workspaceName }`; 403 for another address or an unconfirmed email, 404, 410). POSTs, so the token travels in the body, never in a URL.
- `/api/flows` (built, 009): `GET` the list (newest edited first, with `live` and `liveVersion`), `POST` `{ name }` (201, starts with a trigger), `GET /{id}`, `PUT /{id}` `{ name, definition }` saves the draft (400 for a bad shape or an unknown step type), `POST /{id}/publish` (200 `{ version }`, or 400 with `problems: [{ nodeId, message }]` as a `ProblemDetail` property), `POST /{id}/unpublish` (204). 404 for another workspace's flow. Planned: list versions, delete, copy.
- `/api/progress` (built, 015): `GET` → `{ badges: [{ badge, earnedAt }], checklist: [{ step, done }] }`, every badge in order with `earnedAt` null while still to earn; the checklist is five of the badges.
- `/api/activity` (built, 014): `GET` the current workspace's newest 50 items, `{ id, kind, occurredAt, actor: { name } | null, flow: { id, name } | null, details }`. Names are joined in when read, so a renamed bot shows its current name. `GET /api/activity/numbers` (slice 4): `{ liveFlows, messagesReceived, runsCompleted, since }`, the last two summed from `activity_counts` over the last 7 UTC days, today included.

**Calls out to:** nothing external.

## Key rules

- Editing always changes the draft. Publishing creates a new `flow_version`, and versions never change after that.
- A published version holds everything the engine needs (nodes, connections, trigger rules), so the engine never has to call back here.
- **Check before publishing** (`FlowChecker`, pure): one trigger with a non-blank keyword and a step after it; lines between steps that exist, from ports they have, one per output, none into the trigger; every step reachable from the trigger; Send message text present and at most 4096 characters; no duplicate step IDs; no keyword another live bot in the workspace uses. Each problem names its step, so the builder can ring it.
- **010's checks** (`FlowChecker`): each step's outputs (`next`; a Condition's `yes`/`no`; a Parse's `found`/`notFound`). An Ask question needs text and a name; a Condition an answer, an operator, and a value unless it checks for empty (a number for more/less than); a Set variable a name and a value of at most 1000 characters; a Parse an answer to read, a kind and a name. Names: a letter, then letters, digits or `_`, at most 40 (`VARIABLE_NAME`, the same as the builder's `isVariableName`), at most 50 per bot. Every `{{vars.x}}` in a text, a Condition's answer and a Parse's source must be kept by some step anywhere in the flow (not necessarily before it).
- **011's checks** (`FlowChecker`): a Send template needs a template picked and as many non-blank values as its copied header and body have distinct `{{n}}`, each at most 1000. With "Wait for a tap" it needs quick replies (none called "other"), and its outputs are the replies' texts plus `other`. Buttons: text 1–1024, 1–3 buttons, titles 1–20; List: text 1–1024, button label 1–20, 1–10 choices, titles 1–24, descriptions at most 72. Choice titles differ (case and spaces around ignored), IDs are `[A-Za-z0-9_-]{1,40}` and not `other`, and each choice is an output, plus `other`. Meta's limits, so a bot never publishes what Meta would refuse.
- **012's checks** (`FlowChecker`): Hand over has no outputs, so any line from it is refused, and its note is at most 500 characters (`MAX_NOTE_LENGTH`), with its `{{…}}` checked like any text. Delay leaves by `next` and lasts from 1 minute to 24 hours (`MIN_DELAY`, `MAX_DELAY`).
- **013's checks** (`FlowChecker`): a Webhook leaves by `worked` and `didntWork`, and needs an absolute `https://` address with a host, no user info, at most 2000 characters (`MAX_URL_LENGTH`). Only the shape: whether it leads somewhere public is the engine's check on every call, since DNS can change. At most 10 saves (`MAX_SAVES`), each a place of names and list positions between dots, without spaces or empty steps (`ANSWER_PATH`), and a valid name, which then counts as kept for `{{vars.x}}`.
- **Every `{{…}}` must be one Hatch fills in:** `{{contact.name}}`, `{{contact.phone}}` or `{{vars.x}}` (`checkPlaceholdersIn`, 2026-12-11). Anything else would go out as typed.
- **Loops only through a waiting step** (`FlowPaths`, which also checks every step is reachable): cycles are looked for depth first with each waiting step's outgoing edges left out, so a loop that waits for the customer passes and any other is refused (010). Waiting steps: Ask question, and since 011 Buttons, List and a Send template that waits for a tap. A Delay isn't one (012): a loop through only a Delay would message the customer forever.
- **Saving checks only the shape** (name, lists present, nothing null, every keyword has text; 009, Bugs fixed). Config is checked at publish, so an unfinished draft always saves.
- **Keywords are compared `strip().toLowerCase(Locale.ROOT)`** (`FlowChecker.normalized`). flow-engine's `TriggerMatcher` matches the same way; change both together.
- **Last write wins** on a draft: two tabs on one flow overwrite each other.
- Gamification reacts to events. It never blocks or slows down the real work. A badge is awarded with `ProgressService.award` inside the transaction of what earned it (`MANDATORY`).
- **The feed stores what happened, not sentences** (014): the frontend writes the sentence. Publish and turn-off record their item inside `PublishService`'s transaction (`ActivityService` requires one), so a rolled-back publish leaves nothing.
- OAuth2 resource server: every request carries a Keycloak access token, and the user is the token's `sub`. No passwords or credentials are stored here.
- **Joining a workspace needs a confirmed email** (018): `POST /api/invites/accept` (017) refuses a token whose `email_verified` isn't `true` (a missing claim counts as false) with 403 and `code: email-not-confirmed`, before the email match, so the invite stays usable. Keycloak already keeps unconfirmed accounts from signing in; this covers sessions from before it did (`EmailNotConfirmedException`).
- Every refusal's `detail` is written for the customer, since the app shows it. A `ProblemDetail` also carries `code` when a page must tell one refusal from the others; `email-not-confirmed` is the only one so far.
- Every customer table has a `workspace_id` (with a foreign key to `workspaces`) marked with Hibernate's `@TenantId`. `tenancy/WorkspaceTenantResolver` supplies the workspace from `X-Workspace-Id`, or `NO_WORKSPACE` outside a workspace request. Hibernate then filters queries and `findById`, and fills in `workspace_id` on insert. Never scope by hand.
- Users, workspaces and memberships are not workspace-scoped: they're what tenancy is built on.
- **Only the owner manages the team** (017): inviting, revoking and removing go through `MembershipService.requireOwner` (403, `NotWorkspaceOwnerException`). The owner can't leave or be removed (`OwnerStaysException`, 409), since there's no handing over. A removed member keeps access for up to the gateway's 60-second membership cache.
- **An invite is found without knowing its workspace** (017): `findWorkspaceIdByTokenHashAcrossWorkspaces` (the native exception, decisions.md 2026-12-05), then the rest runs inside `WorkspaceScope.call(workspaceId, ...)`, which wins over the caller's own header. Accepting works once, only for the invite's address (case ignored), and is idempotent: someone already on the team just gets the workspace back.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

- Flyway refuses to start when a migration it has applied is missing from the code. Never delete a migration that has run on staging: undo it with a new one (015: `V8` made `xp_awards`, `V9` drops it).
- A badge and what earned it share one `occurred_at`; `findNewest` breaks the tie with the badge first, or the feed's order would change between reloads (015).
- Each `@RabbitListener` queue has its own consumer thread, so two listeners can change the same row at once. An entity that more than one listener updates needs `@Version` (as `ActivityCount` has, 014), or one listener's save puts back the other's old values.
- The other live bots' keywords come from one JPQL join (`findLiveFlowsOtherThan`), still filtered by `@TenantId`.
- The engine sends any `{{…}}` it can't fill in exactly as typed (`MessageText`), so `FlowChecker` is the only guard against a mistyped placeholder. A new placeholder the engine fills in (say `{{contact.email}}`) must be added to the checker's `CONTACT_FIELDS` too, or every bot using it will be refused (010, Bugs fixed, 2026-12-11).
- A field added to a step's record needs a default in the record's constructor: drafts are raw JSON, read back as records on every open, and Jackson 3 refuses a missing primitive. 011's `waitForTap` broke opening older bots until it became a defaulted `Boolean` (011, Bugs fixed).
- The publish event goes out before the commit, as the inbox does with replies. If the commit then fails (say, two tabs publishing one bot at once, so both pick version n and one hits `UNIQUE (flow_id, version)`), the engine may already hold that version n. The next publish reuses n, and the engine skips it as already stored, so the two services disagree on what n says. Rare; an outbox, or dedupe on something other than the number, would close it (009, Follow-ups).

## Open questions

- Team roles: owner and member since 017. What a member may not do (the webhook secret's Rotate first, decisions.md 2026-12-12) is still open; flow-engine would need the role.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `platform` database, RabbitMQ and health. No tables yet.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): resource server, Flyway V1 (users, workspaces, memberships), `/api/me` (find or register), `/internal/memberships` for the gateway, and the `@TenantId` resolver.
- [009-first-bot](../features/009-first-bot/technical.md): `flows` and the drafts API (slice 1), `FlowChecker`, `flow_versions`, publish and turn off with their events, and its `ApiExceptionHandler` (slice 2).
- [010-variables-and-logic](../features/010-variables-and-logic/technical.md): `FlowChecker`'s node and edge renames (slice 1), then the rules for Ask question, names, kept values and loops (slice 2), Condition (slice 3), Set variable (slice 4) and Parse (slice 5). The check for unknown `{{…}}` (Bugs fixed, 2026-12-11).
- [011-send-template-and-choices](../features/011-send-template-and-choices/technical.md): `FlowChecker`'s rules and outputs for Send template (slices 1, 4), Buttons (slice 2) and List (slice 3); `FlowPaths` counts them as waiting.
- [012-hand-over-and-delay](../features/012-hand-over-and-delay/technical.md): `FlowChecker`'s rules for Hand over (slice 1) and Delay (slice 3).
- [013-webhook-step](../features/013-webhook-step/technical.md): `FlowChecker`'s address rules (slice 1) and save rows (slice 2).
- [015-gamification](../features/015-gamification/technical.md): XP (slice 1, removed); `progress/`, `badges`, `GET /api/progress`, the `message.send` listener and the V10 backfill (slice 2). Slices 3 and 4 (streaks, the celebration badge) dropped.
- [017-team-members](../features/017-team-members/technical.md): `V11` `workspace_invites`, invite, lookup and accept (slice 1); the team and pending invites, revoke, `MEMBER_JOINED` (slice 2); remove and leave (slice 3).
- [018-email-verification](../features/018-email-verification/technical.md): accepting an invite needs `email_verified` (slice 3).
- [014-dashboard-and-activity-feed](../features/014-dashboard-and-activity-feed/technical.md): `activity_items`, `GET /api/activity`, publish and turn-off on the feed (slice 1); the first listeners, `WorkspaceScope`, counts and processed events, and items for a connected number, the first message and message milestones (slice 2); `flow.run.completed` counted per day and per bot, with bot milestones (slice 3); `GET /api/activity/numbers` (slice 4).

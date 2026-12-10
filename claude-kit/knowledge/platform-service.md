# platform-service

> **Status:** running on staging: users, workspaces, memberships and tenancy (002), flows with drafts, checks, publish and turn off (009) · **Base package:** `com.hatch.platform` · **Port:** 8081 · **Database:** `platform`
> Loaded automatically when working in `services/platform-service/`. Keep it short and true. Run `/sync-knowledge platform-service` if it drifts from the code.

## What it does

Everything the website needs that isn't chat or WhatsApp itself: user profiles, workspaces and team members, flows as the user designs them, and the gamification layer (XP, levels, badges, streaks, activity feed). Login itself is Keycloak's job.

## What it owns

- The `platform` database and its Postgres user. No other service's user can connect to it.
- `users`: a local profile per Keycloak user, keyed by Keycloak's user ID (the token's `sub`) and created on first login. No passwords.
- `workspaces` (the tenants) and `workspace_members` (who belongs to which workspace, with a role)
- `flows` (`flow/`, 009): name, the draft definition (JSONB, `com.hatch.events.flow.FlowDefinition`), `live_version` (null when off), `created_at`, `updated_at`.
- `flow_versions` (`flow/`, 009): published copies that never change: definition, `published_at`, `published_by` (Keycloak `sub`). `UNIQUE (flow_id, version)`.
- Trigger rules: for now the trigger step's keywords, inside the definition. Other kinds come later.
- Gamification: XP, levels, badges, streaks, activity feed items

## Talks to

**Listens to:** `account.connected`, `message.sent`, `message.received`, `flow.run.completed`. These are only for gamification and the activity feed.

**Listens to** nothing yet: the above are planned.

**Publishes:** `flow.published` (with the full definition) and `flow.unpublished`, just before the publish or turn-off commits (`PublishService`).

**REST endpoints (planned):**

- `/api/me`: the current user and the workspaces they belong to (personal one first). The first call for a Keycloak user creates them and "`<first name>`'s workspace" with them as owner (`me/MeService`). Later calls refresh their name and email from the token.
- `/internal/memberships?workspace=<id>`: for the gateway only (never routed from outside). 200 with the caller's role in that workspace, or 404.
- `/api/workspaces`: workspace and team members
- `/api/flows` (built, 009): `GET` the list (newest edited first, with `live` and `liveVersion`), `POST` `{ name }` (201, starts with a trigger), `GET /{id}`, `PUT /{id}` `{ name, definition }` saves the draft (400 for a bad shape or an unknown step type), `POST /{id}/publish` (200 `{ version }`, or 400 with `problems: [{ nodeId, message }]` as a `ProblemDetail` property), `POST /{id}/unpublish` (204). 404 for another workspace's flow. Planned: list versions, delete, copy.
- `/api/progress`: XP, level, badges, streak
- `/api/activity`: the dashboard feed

**Calls out to:** nothing external.

## Key rules

- Editing always changes the draft. Publishing creates a new `flow_version`, and versions never change after that.
- A published version holds everything the engine needs (nodes, connections, trigger rules), so the engine never has to call back here.
- **Check before publishing** (`FlowChecker`, pure): one trigger with a non-blank keyword and a step after it; lines between steps that exist, from ports they have, one per output, none into the trigger; every step reachable from the trigger; Send message text present and at most 4096 characters; no loops (until steps can wait, 010); no duplicate step IDs; no keyword another live bot in the workspace uses. Each problem names its step, so the builder can ring it.
- **Saving checks only the shape** (name, lists present, nothing null, every keyword has text; 009, Bugs fixed). Config is checked at publish, so an unfinished draft always saves.
- **Keywords are compared `strip().toLowerCase(Locale.ROOT)`** (`FlowChecker.normalized`). flow-engine's `TriggerMatcher` matches the same way; change both together.
- **Last write wins** on a draft: two tabs on one flow overwrite each other.
- Gamification reacts to events. It never blocks or slows down the real work.
- OAuth2 resource server: every request carries a Keycloak access token, and the user is the token's `sub`. No passwords or credentials are stored here.
- Every customer table has a `workspace_id` (with a foreign key to `workspaces`) marked with Hibernate's `@TenantId`. `tenancy/WorkspaceTenantResolver` supplies the workspace from `X-Workspace-Id`, or `NO_WORKSPACE` outside a workspace request. Hibernate then filters queries and `findById`, and fills in `workspace_id` on insert. Never scope by hand.
- Users, workspaces and memberships are not workspace-scoped: they're what tenancy is built on.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

- The other live bots' keywords come from one JPQL join (`findLiveFlowsOtherThan`), still filtered by `@TenantId`.
- The publish event goes out before the commit, as the inbox does with replies. If the commit then fails (say, two tabs publishing one bot at once, so both pick version n and one hits `UNIQUE (flow_id, version)`), the engine may already hold that version n. The next publish reuses n, and the engine skips it as already stored, so the two services disagree on what n says. Rare; an outbox, or dedupe on something other than the number, would close it (009, Follow-ups).

## Open questions

- Team roles: just owner and member, or more? Keep it to owner and member unless we need more.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `platform` database, RabbitMQ and health. No tables yet.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): resource server, Flyway V1 (users, workspaces, memberships), `/api/me` (find or register), `/internal/memberships` for the gateway, and the `@TenantId` resolver.
- [009-first-bot](../features/009-first-bot/technical.md): `flows` and the drafts API (slice 1), `FlowChecker`, `flow_versions`, publish and turn off with their events, and its `ApiExceptionHandler` (slice 2).

# platform-service

> **Status:** running on staging: users, workspaces, memberships and tenancy (002) · **Base package:** `com.hatch.platform` · **Port:** 8081 · **Database:** `platform`
> Loaded automatically when working in `services/platform-service/`. Keep it short and true. Run `/sync-knowledge platform-service` if it drifts from the code.

## What it does

Everything the website needs that isn't chat or WhatsApp itself: user profiles, workspaces and team members, flows as the user designs them, and the gamification layer (XP, levels, badges, streaks, activity feed). Login itself is Keycloak's job.

## What it owns

- The `platform` database and its Postgres user. No other service's user can connect to it.
- `users`: a local profile per Keycloak user, keyed by Keycloak's user ID (the token's `sub`) and created on first login. No passwords.
- `workspaces` (the tenants) and `workspace_members` (who belongs to which workspace, with a role)
- `flows` (the editable draft) and `flow_versions` (published copies that never change)
- Trigger rules, stored inside each flow version
- Gamification: XP, levels, badges, streaks, activity feed items

## Talks to

**Listens to:** `account.connected`, `message.sent`, `message.received`, `flow.run.completed`. These are only for gamification and the activity feed.

**Publishes:** `flow.published` (with the full definition), `flow.unpublished`.

**REST endpoints (planned):**

- `/api/me`: the current user and the workspaces they belong to (personal one first). The first call for a Keycloak user creates them and "`<first name>`'s workspace" with them as owner (`me/MeService`). Later calls refresh their name and email from the token.
- `/internal/memberships?workspace=<id>`: for the gateway only (never routed from outside). 200 with the caller's role in that workspace, or 404.
- `/api/workspaces`: workspace and team members
- `/api/flows`: create and edit drafts, publish, list versions
- `/api/progress`: XP, level, badges, streak
- `/api/activity`: the dashboard feed

**Calls out to:** nothing external.

## Key rules

- Editing always changes the draft. Publishing creates a new `flow_version`, and versions never change after that.
- A published version holds everything the engine needs (nodes, connections, trigger rules), so the engine never has to call back here.
- Check the structure before publishing: the flow has a trigger, every node is reachable, and every path ends somewhere.
- Gamification reacts to events. It never blocks or slows down the real work.
- OAuth2 resource server: every request carries a Keycloak access token, and the user is the token's `sub`. No passwords or credentials are stored here.
- Every customer table has a `workspace_id` (with a foreign key to `workspaces`) marked with Hibernate's `@TenantId`. `tenancy/WorkspaceTenantResolver` supplies the workspace from `X-Workspace-Id`, or `NO_WORKSPACE` outside a workspace request. Hibernate then filters queries and `findById`, and fills in `workspace_id` on insert. Never scope by hand.
- Users, workspaces and memberships are not workspace-scoped: they're what tenancy is built on.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

None yet.

## Open questions

- Team roles: just owner and member, or more? Keep it to owner and member unless we need more.

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `platform` database, RabbitMQ and health. No tables yet.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): resource server, Flyway V1 (users, workspaces, memberships), `/api/me` (find or register), `/internal/memberships` for the gateway, and the `@TenantId` resolver.

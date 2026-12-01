# Feature board

`/feature-start` and `/feature-done` keep this up to date. Statuses: `planned`, `in progress`, `done`.

## Milestones

1. **Skeleton:** repo layout, docker-compose (Postgres, RabbitMQ), all services start, gateway routes, Angular shell, login with Keycloak and workspaces. ← **current**
2. **Live inbox:** connect a WhatsApp number, receive messages through the webhook, show them live, reply from the inbox. This is the first real demo.
3. **Templates:** sync templates and send one from the inbox.
4. **Flows:** flow builder UI, and the engine with basic nodes and keyword triggers.
5. **Integrations:** webhook node and database node.
6. **Fun stuff:** gamification, dashboard, activity feed, analytics, polish.
7. **Wrap up:** hardening, tests, deployment, report.

## Features

| # | Feature | Milestone | Status | Docs |
|---|---|---|---|---|
| 001 | Project skeleton | 1. Skeleton | in progress | [technical](001-project-skeleton/technical.md) · [product](001-project-skeleton/product.md) |
| 003 | Staging server | 7. Wrap up (pulled forward) | in progress | [technical](003-staging-server/technical.md) · [product](003-staging-server/product.md) |

002 is reserved for Login and workspaces (Keycloak), next after 001.

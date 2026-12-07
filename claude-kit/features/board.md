# Feature board

`/feature-start` and `/feature-done` keep this up to date. Statuses: `planned`, `in progress`, `done`.

## Milestones

1. **Skeleton:** repo layout, docker-compose (Postgres, RabbitMQ), all services start, gateway routes, Angular shell, login with Keycloak and workspaces. ✓ Done 2026-12-01.
2. **Live inbox:** connect a WhatsApp number, receive messages through the webhook, show them live, reply from the inbox. This is the first real demo. ✓ Done 2026-12-07.
3. **Templates:** sync templates and send one from the inbox. ← **current**
4. **Flows:** flow builder UI, and the engine with basic nodes and keyword triggers.
5. **Integrations:** webhook node and database node.
6. **Fun stuff:** gamification, dashboard, activity feed, analytics, polish.
7. **Wrap up:** hardening, tests, deployment, report.

## Features

| # | Feature | Milestone | Status | Docs |
|---|---|---|---|---|
| 001 | Project skeleton | 1. Skeleton | done | [technical](001-project-skeleton/technical.md) · [product](001-project-skeleton/product.md) |
| 002 | Login and workspaces | 1. Skeleton | done | [technical](002-login-and-workspaces/technical.md) · [product](002-login-and-workspaces/product.md) |
| 003 | Staging server | 7. Wrap up (pulled forward) | in progress | [technical](003-staging-server/technical.md) · [product](003-staging-server/product.md) |
| 004 | Connect a number and receive messages | 2. Live inbox | done | [technical](004-connect-and-receive/technical.md) · [product](004-connect-and-receive/product.md) |
| 005 | Live chat and replies | 2. Live inbox | done | [technical](005-live-chat-and-replies/technical.md) · [product](005-live-chat-and-replies/product.md) |
| 006 | Meta simulator | 2. Live inbox (tooling) | in progress | [technical](006-meta-simulator/technical.md) · [product](006-meta-simulator/product.md) |

005 completed milestone 2. Next: a feature for milestone 3 (template sync, then sending one from a closed chat).

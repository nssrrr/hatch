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
| 007 | Template sync | 3. Templates | in progress | [technical](007-template-sync/technical.md) · [product](007-template-sync/product.md) |
| 009 | First bot | 4. Flows | done | [technical](009-first-bot/technical.md) · [product](009-first-bot/product.md) |
| 010 | Variables and logic | 4. Flows | in progress | [technical](010-variables-and-logic/technical.md) · [product](010-variables-and-logic/product.md) |

005 completed milestone 2. Milestone 3 is 007 (template sync), then 008 (send a template, which reopens a closed chat).

Milestone 4 runs alongside it, split in three: 009 (first bot: builder, publish, keyword trigger, send message; done 2026-12-10), 010 (starts with the structural fixes from 009's review, then variables and logic: variables panel, set variable, condition, parse, ask question), 011 (WhatsApp actions: buttons and lists, send template, hand over to a human, delay).

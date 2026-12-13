# Feature board

`/feature-start` and `/feature-done` keep this up to date. Statuses: `planned`, `in progress`, `done`.

## Milestones

1. **Skeleton:** repo layout, docker-compose (Postgres, RabbitMQ), all services start, gateway routes, Angular shell, login with Keycloak and workspaces. ✓ Done 2026-12-01.
2. **Live inbox:** connect a WhatsApp number, receive messages through the webhook, show them live, reply from the inbox. This is the first real demo. ✓ Done 2026-12-07.
3. **Templates:** sync templates and send one from the inbox. ✓ Done 2026-12-12.
4. **Flows:** flow builder UI, and the engine with basic nodes and keyword triggers. ✓ Done 2026-12-12.
5. **Integrations:** webhook node. ✓ Done 2026-12-12. (The database node was dropped: decisions.md, 2026-12-12.)
6. **Fun stuff:** gamification, dashboard, activity feed, analytics, polish. ← **current**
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
| 007 | Template sync | 3. Templates | done | [technical](007-template-sync/technical.md) · [product](007-template-sync/product.md) |
| 008 | Send a template | 3. Templates | done | [technical](008-send-a-template/technical.md) · [product](008-send-a-template/product.md) |
| 009 | First bot | 4. Flows | done | [technical](009-first-bot/technical.md) · [product](009-first-bot/product.md) |
| 010 | Variables and logic | 4. Flows | done | [technical](010-variables-and-logic/technical.md) · [product](010-variables-and-logic/product.md) |
| 011 | Send template and choices | 4. Flows | done | [technical](011-send-template-and-choices/technical.md) · [product](011-send-template-and-choices/product.md) |
| 012 | Hand over and Delay | 4. Flows | done | [technical](012-hand-over-and-delay/technical.md) · [product](012-hand-over-and-delay/product.md) |
| 013 | Webhook step | 5. Integrations | done | [technical](013-webhook-step/technical.md) · [product](013-webhook-step/product.md) |
| 014 | Dashboard and activity feed | 6. Fun stuff | done | [technical](014-dashboard-and-activity-feed/technical.md) · [product](014-dashboard-and-activity-feed/product.md) |
| 015 | Gamification | 6. Fun stuff | done | [technical](015-gamification/technical.md) · [product](015-gamification/product.md) |
| 016 | Polish | 6. Fun stuff | in progress | [technical](016-polish/technical.md) · [product](016-polish/product.md) |
| 017 | Team members | 1. Skeleton (002's follow-up) | done | [technical](017-team-members/technical.md) · [product](017-team-members/product.md) |
| 018 | Email verification | 1. Skeleton (002's follow-up) | done | [technical](018-email-verification/technical.md) · [product](018-email-verification/product.md) |

005 completed milestone 2. Milestone 3 was 007 (template sync), then 008 (send a template, which reopens a closed chat); both closed on 2026-12-12 after their real-Meta check. Meta accepted the template, but delivery waits on Meta verifying the business (008, Follow-ups).

Milestone 4 runs alongside it, split in three: 009 (first bot: builder, publish, keyword trigger, send message; done 2026-12-10), 010 (the structural fixes from 009's review, then variables and logic: ask question, condition, set variable, the variables panel, parse; done 2026-12-10), 011 (send template, buttons and lists, and waiting for a template's quick reply; done 2026-12-11), then 012 (hand over to a human, delay), split off 011 when it was planned (2026-12-11; done 2026-12-12). That finished milestone 4.

Milestone 6 started with 014 (the dashboard: an activity feed with milestones and three quick numbers; done 2026-12-12), then 015 (gamification: badges and a getting-started checklist; done 2026-12-12). XP and levels were built and taken out, and streaks and the celebration badge were dropped, all the same day. Analytics and polish are what's left of the milestone.

Milestone 5 was 013 alone (the Webhook step: call the business's system, keep values from its answer, signed calls; done 2026-12-12). The Database step was dropped from scope the same day, which finished the milestone.

# frontend

> **Status:** not started · **Port:** 4200 in development (proxies to the gateway on 8080)
> Loaded automatically when working in `frontend/`. Keep it short and true. Run `/sync-knowledge frontend` if it drifts from the code.

## What it does

The Angular app. Everything the user sees: onboarding, the dashboard, the flow builder, the inbox, templates and settings. It talks only to the gateway, over REST and one WebSocket connection.

## Feature areas (planned)

| Folder | Screens |
|---|---|
| `auth/` | Log in, sign up |
| `onboarding/` | Checklist with a progress bar, connect a WhatsApp number |
| `dashboard/` | Activity feed, XP and level, badges, streak, quick stats |
| `flows/` | Flow list as cards, the flow builder canvas, publish |
| `inbox/` | Conversation list, chat view, takeover, template picker |
| `templates/` | Template gallery with approval status |
| `settings/` | Workspace, team, WhatsApp numbers, database connections |

## Key rules

- Follow the design vibe and brand in `CLAUDE.md`. Dark mode from day one.
- Every API response has a typed model.
- One WebSocket connection for the whole app, shared by the features that need live updates.
- No secrets in the frontend, ever. Tokens and passwords are write-only fields.

## Gotchas

None yet.

## Open questions

- Flow builder canvas library. Ask me before adding one.
- Styling: Tailwind, or SCSS with design tokens? Which component library, if any?

## Features

None yet.

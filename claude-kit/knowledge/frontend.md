# frontend

> **Status:** shell, theme, placeholders, status page (001), sign-in, account chip and workspace menu (002), connecting a number in Settings and a read-only inbox that polls (004), live on staging · **Port:** 4200 in development (proxies `/api` and `/ws` to the gateway on 8080)
> Loaded automatically when working in `frontend/`. Keep it short and true. Run `/sync-knowledge frontend` if it drifts from the code.

## What it does

The Angular app (Angular 22, standalone components, signals, zoneless). Everything the user sees: onboarding, the dashboard, the flow builder, the inbox, templates and settings. It talks only to the gateway, over REST and, later, one WebSocket connection.

## What's built

| Path | What it is |
|---|---|
| `src/app/app.*` | The shell: a left rail with navigation, which becomes a top bar plus bottom tabs under 760px. Also the theme toggle. |
| `src/app/app.routes.ts` | Routes. `/status` is public. The five sections sit under one parent route guarded by `signedInGuard`, so new sections are protected by default. Dashboard, Flows and Templates still use `ComingSoonPage` with their text in route `data`. |
| `src/app/auth/` | `AuthService` (current user signal, sign in, sign out by form POST with CSRF), `signedInGuard` on the five sections, avatar initials. |
| `src/app/workspace/` | `WorkspaceService` (current workspace signal, remembered in `localStorage`), `workspaceInterceptor` (adds `X-Workspace-Id` to every `/api/` call), `WorkspaceMenu` (the workspace name in the account chip, which opens the switcher) and `workspace.models.ts`. |
| `src/app/coming-soon/` | Placeholder page (title, mascot, one line). |
| `src/app/settings/` | `SettingsPage`: connect a WhatsApp number (the form is the empty state), then a card per connected number. `WhatsAppAccountsService` talks to `/api/whatsapp/accounts`. The token is cleared from the page as soon as it's sent. |
| `src/app/inbox/` | `InboxPage` (chat list, open chat, polling every 5 seconds), `ChatView` (bubbles, day dividers, non-text named as "not supported yet"), `ContactAvatar`, `InboxService` (`httpResource`s for `/api/inbox/conversations` and a conversation's messages) and `inbox-display.ts` (labels, previews, "5 min ago"). Read-only until 005. |
| `src/app/status/` | Status page, `StatusService` and models. Checks `/api/status/<id>` for all five parts every 5 seconds, with a 4-second timeout per check. |
| `src/app/shared/mascot/` | The bird as inline SVG, in three poses: `hatched`, `egg` (wobbles), `cracked`. |
| `src/app/shared/icon/` | Eight inline SVG icons. No icon library. |
| `src/app/shared/theme/` | `ThemeService`: follows the OS until the user picks a theme, then saves it in `localStorage`. |
| `src/styles.scss` | Design tokens as CSS variables, light and dark. |

## Feature areas (planned)

| Folder | Screens |
|---|---|
| `auth/` | Login handled by Keycloak through the gateway (002). The app needs a "who am I" call and a logout button. |
| `onboarding/` | Checklist with a progress bar, connect a WhatsApp number |
| `dashboard/` | Activity feed, XP and level, badges, streak, quick stats |
| `flows/` | Flow list as cards, the flow builder canvas, publish |
| `inbox/` | Conversation list, chat view, takeover, template picker |
| `templates/` | Template gallery with approval status |
| `settings/` | Workspace, team, WhatsApp numbers, database connections |

## Key rules

- Follow the design vibe and brand in `CLAUDE.md`. Dark mode from day one.
- Colours come from the tokens in `styles.scss`, and each has a meaning: yolk is the brand and actions, robin means healthy, ember means something is wrong. No raw hex in components except the mascot's fixed eye and beak colours.
- Every API response has a typed model.
- Every backend path starts with `/api` (or `/ws`), so it never collides with an Angular route.
- One WebSocket connection for the whole app, shared by the features that need live updates.
- No secrets in the frontend, ever. With Keycloak, the browser only holds the gateway's session cookie.

## Gotchas

- Staging's Caddy serves the app with `Cache-Control: no-cache`. Without it, browsers keep an old `index.html` and run the previous deploy's bundles (003, Bugs fixed). Keep it when changing the Caddyfile.
- The dev proxy only forwards `/api` and `/ws`. A proxied prefix that matches an Angular route breaks page reloads (see 001's Bugs fixed).
- npm 11 blocks package install scripts by default (esbuild, lmdb). Builds and tests work without them, so leave them blocked.
- Prettier's `printWidth` is 1000 on purpose: lines never wrap.
- Tests run on Vitest through `ng test`. `vi` (fake timers and so on) is available as a global.
- Polling tests fake only `setInterval` (`vi.useFakeTimers({ toFake: ['setInterval'] })`), so `fixture.whenStable()` still works while the fake timers are on.
- `httpResource` runs its request function again whenever a signal it reads changes, and a new request restarts the load (the value resets). Read IDs (a `computed` of the ID), not objects that a poll replaces with new copies.
- `resource.reload()` keeps the current value while it loads, so polling doesn't flicker. A failed reload makes `value()` throw: check `hasValue()` first, or keep the last value with `linkedSignal` (see `InboxPage`).

## Open questions

- Flow builder canvas library. Ask me before adding one.
- A component library or Tailwind, once a form-heavy screen needs one (see the 2026-12-01 decision on SCSS tokens).

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): shell, theme, placeholders, status page.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): sign-in guard, account chip, sign out, current workspace and its header, workspace menu.
- [004-connect-and-receive](../features/004-connect-and-receive/technical.md): Settings with the connect form (slice 2), the read-only inbox (slice 4).

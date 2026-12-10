# frontend

> **Status:** shell, theme, placeholders, status page (001), sign-in, account chip and workspace menu (002), connecting a number in Settings and the inbox (004), replies with ticks, the reply window and live updates over one WebSocket (005), the Flows page, the flow builder and the bot's messages in the inbox (009), live on staging · **Port:** 4200 in development (proxies `/api` and `/ws` to the gateway on 8080)
> Loaded automatically when working in `frontend/`. Keep it short and true. Run `/sync-knowledge frontend` if it drifts from the code.

## What it does

The Angular app (Angular 22, standalone components, signals, zoneless). Everything the user sees: onboarding, the dashboard, the flow builder, the inbox, templates and settings. It talks only to the gateway, over REST and one WebSocket connection.

## What's built

| Path | What it is |
|---|---|
| `src/app/app.*` | The shell: a left rail with navigation, which becomes a top bar plus bottom tabs under 760px. Also the theme toggle. |
| `src/app/app.routes.ts` | Routes. `/status` is public. The five sections sit under one parent route guarded by `signedInGuard`, so new sections are protected by default. Dashboard still uses `ComingSoonPage` with its text in route `data`. `flows/:id` opens the builder. |
| `src/app/auth/` | `AuthService` (current user signal, sign in, sign out by form POST with CSRF), `signedInGuard` on the five sections, avatar initials. |
| `src/app/workspace/` | `WorkspaceService` (current workspace signal, remembered in `localStorage`), `workspaceInterceptor` (adds `X-Workspace-Id` to every `/api/` call), `WorkspaceMenu` (the workspace name in the account chip, which opens the switcher) and `workspace.models.ts`. |
| `src/app/coming-soon/` | Placeholder page (title, mascot, one line). |
| `src/app/settings/` | `SettingsPage`: connect a WhatsApp number (the form is the empty state), then a card per connected number. `WhatsAppAccountsService` talks to `/api/whatsapp/accounts`. The token is cleared from the page as soon as it's sent. |
| `src/app/flows/` | The Flows page and the flow builder (009). `FlowsPage` (cards with a Draft/Live pill, "Hatch a new bot", the egg empty state), `FlowBuilderPage` (owns the draft in a `linkedSignal`, autosave 800 ms after the last change, one save at a time; Publish, Turn off, problems), `FlowCanvas` (hand-rolled: pan, zoom, move, draw lines, by pointer events under one CSS transform), `FlowNodeCard`, `NodePalette`, `NodeInspector`, `PublishCelebration`, `FlowsService`, `flow.models.ts`. The logic is in pure functions: `flow-graph.ts` (every change to a flow, ports, geometry, zoom maths) and `flow-problems.ts` (a refused Publish's problems per step). |
| `src/app/inbox/` | `InboxPage` (chat list, open chat, pending replies until a reload includes them, reloads on `LiveUpdates`, a one-minute clock for "5 min ago" and the countdown), `ChatView` (bubbles, day dividers, sender's name, the bot's bubbles with the bird and "Bot" (009), ticks, "Not sent: …" with the reason, non-text named as "not supported yet"), `Composer` (Enter sends, Shift+Enter is a new line, "Reply window: N hours left", or the closed-window card), `MessageTicks` (clock, one tick, two, read, warning, inline SVG), `ContactAvatar`, `InboxService` (`httpResource`s for the list and a chat, and the reply POST) and `inbox-display.ts` (labels, previews, "5 min ago", `replyTimeLeft`). |
| `src/app/live/` | `LiveUpdates`: the app's one WebSocket, to `/ws/inbox?workspace=<current>`. Emits `{ kind: 'conversation', conversationId }`, and `{ kind: 'catch-up' }` every time it opens. Reconnects after 1 s, 2 s, 4 s… up to 30 s. Moves to the new workspace when it changes. |
| `src/app/status/` | Status page, `StatusService` and models. Checks `/api/status/<id>` for all five parts every 5 seconds, with a 4-second timeout per check. |
| `src/app/shared/mascot/` | The bird as inline SVG, in three poses: `hatched`, `egg` (wobbles), `cracked`. |
| `src/app/shared/icon/` | Eight inline SVG icons. No icon library. |
| `src/app/shared/problem-detail.ts` | The typed shape of our services' error answers (Spring's `ProblemDetail`); read `detail` to show the user why. |
| `src/app/shared/theme/` | `ThemeService`: follows the OS until the user picks a theme, then saves it in `localStorage`. |
| `src/styles.scss` | Design tokens as CSS variables, light and dark. |

## Feature areas (planned)

| Folder | Screens |
|---|---|
| `auth/` | Login handled by Keycloak through the gateway (002). The app needs a "who am I" call and a logout button. |
| `onboarding/` | Checklist with a progress bar, connect a WhatsApp number |
| `dashboard/` | Activity feed, XP and level, badges, streak, quick stats |
| `flows/` | Built in 009. Planned: versions, delete, copy, run history |
| `inbox/` | Conversation list, chat view, takeover, template picker |
| `templates/` | Template gallery with approval status |
| `settings/` | Workspace, team, WhatsApp numbers, database connections |

## Key rules

- Follow the design vibe and brand in `CLAUDE.md`. Dark mode from day one.
- Colours come from the tokens in `styles.scss`, and each has a meaning: yolk is the brand and actions, robin means healthy, ember means something is wrong. No raw hex in components except the mascot's fixed eye and beak colours.
- Every API response has a typed model.
- Every backend path starts with `/api` (or `/ws`), so it never collides with an Angular route.
- The flow builder's canvas is hand-rolled, no canvas library (decisions.md, 2026-12-10). Keep the pointer logic in `FlowCanvas` and the maths in `flow-graph.ts`.
- One WebSocket connection for the whole app (`LiveUpdates`), shared by the features that need live updates. It only says *what* changed; the data always comes over REST. Treat `catch-up` as "anything may have changed".
- A reply's ID is made in the browser (`crypto.randomUUID()`) before posting, so a retry is the same message (decisions.md, 2026-12-06).
- The reply countdown compares the server's `replyWindowClosesAt` with the browser's clock. The 24-hour rule itself isn't coded here.
- No secrets in the frontend, ever. With Keycloak, the browser only holds the gateway's session cookie.

## Gotchas

- Yolk is the same in both themes, but the other tokens are chosen for the page's surfaces, not for yolk. Anything drawn on a yolk bubble or button needs an `-on-yolk` token (`--on-yolk`, `--robin-on-yolk`); check it against `#ffbf2e`, and against the reply bubble's meta line at `opacity: 0.75` (005, Bugs fixed).
- Staging's Caddy serves the app with `Cache-Control: no-cache`. Without it, browsers keep an old `index.html` and run the previous deploy's bundles (003, Bugs fixed). Keep it when changing the Caddyfile.
- The dev proxy only forwards `/api` and `/ws`. A proxied prefix that matches an Angular route breaks page reloads (see 001's Bugs fixed).
- npm 11 blocks package install scripts by default (esbuild, lmdb). Builds and tests work without them, so leave them blocked.
- Prettier's `printWidth` is 1000 on purpose, so lines don't wrap for length. Two rules still wrap whatever the width: a call chain with 3 or more calls (`a().b().c(x)` goes one call per line), and a CSS value with several parts (`transition: a, b`). Don't run `prettier --write` blindly: `settings-page.spec.ts` and `settings-page.scss` are deliberately left as Prettier would complain about.
- Tests run on Vitest through `ng test`. `vi` (fake timers and so on) is available as a global.
- Polling tests fake only `setInterval` (`vi.useFakeTimers({ toFake: ['setInterval'] })`), so `fixture.whenStable()` still works while the fake timers are on.
- `httpResource` runs its request function again whenever a signal it reads changes, and a new request restarts the load (the value resets). Read IDs (a `computed` of the ID), not objects that a poll replaces with new copies.
- Don't call `focus()` on an element the user just clicked: Chrome treats focus set from script as keyboard focus and draws the `:focus-visible` ring. Give it a `tabindex` and let the press focus it (009, Bugs fixed).
- A button that edits a bound text box (inserting a token, say) should cancel `mousedown` so the box keeps the focus, and write to the box itself (`setRangeText`) instead of waiting for `[value]` to re-render, or the next keystrokes get lost (009, Bugs fixed).
- The builder draws lines without measuring the DOM: `FlowNodeCard`'s width and title row match `NODE_WIDTH` and `PORT_OFFSET_Y` in `flow-graph.ts`. Change them together.
- `resource.reload()` keeps the current value while it loads, so polling doesn't flicker. A failed reload makes `value()` throw: check `hasValue()` first, or keep the last value with `linkedSignal` (see `InboxPage`).

## Open questions

- A component library or Tailwind, once a form-heavy screen needs one (see the 2026-12-01 decision on SCSS tokens).

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): shell, theme, placeholders, status page.
- [002-login-and-workspaces](../features/002-login-and-workspaces/technical.md): sign-in guard, account chip, sign out, current workspace and its header, workspace menu.
- [004-connect-and-receive](../features/004-connect-and-receive/technical.md): Settings with the connect form (slice 2), the read-only inbox (slice 4).
- [005-live-chat-and-replies](../features/005-live-chat-and-replies/technical.md): `Composer` and `MessageTicks` (slice 1), the reply window (slice 3), `LiveUpdates` and no more polling (slice 4).
- [009-first-bot](../features/009-first-bot/technical.md): `flows/`: the Flows page and the builder (slice 1), Publish, Turn off and the celebration (slice 2); the bot's bubbles in the inbox (slice 4).

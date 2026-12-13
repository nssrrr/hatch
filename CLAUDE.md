# Hatch

## About me and this project

This is my final year project. I'm a senior software developer working full time, so you don't need to explain the basics. Talk to me like a colleague. I've put this project off for a long time, so what I need most from you is momentum: small steps that actually run, not big plans.

**The project:** Hatch, a no-code WhatsApp chatbot automation platform. A business connects its WhatsApp Business account and can then:

- **Build chatbot flows visually.** Drag and drop steps, no code.
- **Use their approved WhatsApp templates** in flows and send them from the platform.
- **Call webhooks** from a flow to send data to their own systems and use what comes back.
- **See their WhatsApp chats live** and reply directly from the platform, like a shared inbox.
- **Set trigger rules** that decide when a chatbot starts (keywords, first message, button replies, etc.).

We integrate with Meta's WhatsApp Cloud API, plus the Business Management API for templates.

## How I want you to work

- Be direct. Short explanations, no filler.
- Build in thin vertical slices: get something I can run end to end, then grow it.
- Ask me before you add a new service, add a dependency, make a big database schema change, or change anything in the Stack or Architecture sections.
- Don't touch code that isn't part of the task. No drive-by refactors.
- Anything bigger than a small fix goes through the feature pipeline below.
- **Run and check on the staging server, not my laptop.** Write code locally, run the automated tests locally (Testcontainers needs Docker Desktop), then deploy with `node infra/deploy.mjs` and check the slice on `https://hatchbot.chat`. Don't leave the Compose stack running on my laptop; stop local containers when the tests are done.
- If something in this file or the kit is out of date, tell me and update it.

## Code principles

@claude-kit/principles/code-principles.md

## The Claude kit

`claude-kit/` is how we work on this project. See `claude-kit/README.md` for the full guide.

| Path | What it is |
|---|---|
| `claude-kit/principles/` | My code rules. Always loaded. |
| `claude-kit/knowledge/<service>.md` | What each service does, owns and talks to. Loaded automatically when you work inside that service. |
| `claude-kit/features/` | The feature board, plus one folder per feature holding `technical.md` and `product.md`. |
| `claude-kit/decisions.md` | Log of real decisions and why we made them. |
| `claude-kit/templates/` | Templates for feature docs and knowledge files. |
| `claude-kit/hooks/` | Scripts the hooks run. |

Skills and agents live in `.claude/` because that's where Claude Code looks for them.

### The feature pipeline

1. `/whats-next`: where we are and the next small step.
2. `/feature-start <idea>`: plan the feature, create its two docs, get my OK.
3. Build it in thin slices.
4. `/bugfix <what's wrong>`: any bug, any time. Reproduce, test, fix, log.
5. `/feature-done`: principles review, tests, finish both docs, update knowledge files and the board.
6. `/sync-knowledge <service>`: refresh a knowledge file that's drifted from the code.
7. `/fyp-report <chapter>`: turn the kit into report chapters.

While building, log problems and bugs in the feature's `technical.md` **as they happen**, not at the end. Details get lost otherwise, and my report needs them.

When we make a real decision, add a short entry to `claude-kit/decisions.md`.

After every file edit, a hook checks Java and TypeScript against the code principles and sends you anything it finds. Fix it straight away.

## Feature board

@claude-kit/features/board.md

## Stack

- **Frontend:** Angular (latest stable). Standalone components, signals for state, the built-in control flow (`@if`, `@for`). No NgRx unless we really need it.
- **Backend:** Spring Boot 4.2, Spring Cloud 2026.0, Java 25 (LTS), Maven through the wrapper (`services/mvnw`).
- **Database:** PostgreSQL. Each service owns its own database. Flyway for migrations.
- **Messaging between services:** RabbitMQ.
- **Auth:** Keycloak (OAuth2 / OpenID Connect). The gateway is the OAuth2 client and keeps the tokens; the browser only gets an HttpOnly session cookie. Services are OAuth2 resource servers that validate the token. Keycloak knows who you are; platform-service owns workspaces and memberships.
- **Email:** Keycloak sends its own emails (verify email) over SMTP. Locally, Mailpit catches them. On staging they go out for real through Gmail's SMTP server, as `myhatchbot@gmail.com` (decisions.md, 2026-12-13).
- **Multi-tenancy:** a workspace is a tenant. Shared database per service, a `workspace_id` on every customer table, enforced with Hibernate's `@TenantId`.
- **Local setup:** Docker Compose for Postgres, RabbitMQ, Keycloak, Mailpit and any service I'm not working on.
- **Tests:** JUnit 5 and Testcontainers on the backend, Angular's default setup on the frontend.

## Architecture

Microservices, but not too many. Each one has a clear job. The full details are in each service's knowledge file.

| Service | Job |
|---|---|
| `gateway` | Single entry point. Routing, login through Keycloak, passes the user's token on to services. Spring Cloud Gateway. |
| `platform-service` | The website data: users, workspaces, flows (the saved designs), trigger rules, gamification. |
| `whatsapp-connector` | The only service that talks to Meta. Webhooks in, messages out. Owns the WhatsApp numbers, access tokens and templates. |
| `flow-engine` | Runs the chatbots. Matches triggers, runs flows step by step, runs webhook steps. Owns each workspace's webhook signing secret. |
| `inbox-service` | Live chat. Contacts, conversation history, WebSocket updates, human takeover. |
| `shared-events` | Not a service. A small module holding only the event records. |
| `meta-simulator` | Not part of Hatch. A stand-in for Meta (Graph API and webhooks) with a pretend phone, for testing without real numbers. Runs on the staging server as its own compose project, at its own HTTPS address. |

How a message moves through the system:

```
Meta → whatsapp-connector → message.received → flow-engine + inbox-service
flow-engine / inbox-service → message.send → whatsapp-connector → Meta
Angular ⇄ gateway ⇄ platform-service / inbox-service (REST + WebSocket)
```

Rules:

- Anything message-related goes through RabbitMQ. Services only call each other over REST when they need an immediate answer.
- Each service owns its own tables. No service reads another service's database.
- Don't add another service without asking me.

## Rules every service follows

- **24-hour window:** free-form WhatsApp messages can only be sent within 24 hours of the customer's last message. After that, only approved templates. Every part of the system that sends or shows messages respects this.
- **Workspaces:** every query on customer data is scoped by workspace, through `@TenantId`, not by hand. The current workspace comes with each request and is checked against the user's memberships before any data is touched. One customer must never see another customer's data.
- **Secrets:** WhatsApp tokens are encrypted at rest. Never logged, never sent to the frontend. Webhook signing secrets are encrypted at rest too, but a workspace's members can see theirs, since they need it to check signatures (decisions.md, 2026-12-12). Only the service that uses a secret stores it.
- **Duplicates:** Meta and RabbitMQ can both deliver the same thing twice. Every event handler is idempotent.

## Design and UI vibe

A business tool first: crisp and enterprise-grade, with a light gamified layer on top. Something a business trusts that's still pleasant to use.

- Looks like a modern SaaS product: small corners (6–8px, from the radius tokens), 1px borders, light shadows, Inter, a restrained palette with yolk as the accent, avatars, quick and subtle animations (no bounces or hover lifts), dark mode.
- Flow steps are colour-coded by what they do (messages, questions, logic, integrations, timing and team), in the palette and on the canvas.
- The inbox should feel like a messaging app, not a ticketing system.
- Light gamification: badges for milestones (first flow published, first 100 messages, first template sent), onboarding as a checklist with a progress bar, a small celebration when a flow goes live.
- An activity feed on the dashboard, like a social timeline ("Your Welcome Bot just handled 50 chats 🎉").
- The flow builder is the main screen. Dragging things around should feel smooth and satisfying.
- Don't overdo it. Gamification never gets in the way of getting work done.

**Brand:**

- The mascot is a small bird. Use it in empty states, onboarding and celebrations.
- Creating a bot is "hatching" one. The main create button says "Hatch a new bot".
- Never use "WhatsApp", "Whats" or "Wa" in our name, logo or domain (Meta's brand rules). Only mention WhatsApp to describe what we connect to, e.g. "Connect your WhatsApp Business account".

## Project layout

```
hatch/
  CLAUDE.md
  .claude/                 skills, agents, hook settings
  claude-kit/              principles, knowledge, features, decisions, templates, hooks
  frontend/                Angular app
  services/
    gateway/
    platform-service/
    whatsapp-connector/
    flow-engine/
    inbox-service/
    shared-events/         event records only
    meta-simulator/        stand-in for Meta, not part of Hatch
  infra/                   docker-compose and local config (comes with the skeleton)
    simulator/             install files for the simulator (on the staging server)
  docs/report/             FYP report drafts (made by /fyp-report)
```

Maven group ID is `com.hatch`. Each service has its own base package: `com.hatch.gateway`, `com.hatch.platform`, `com.hatch.connector`, `com.hatch.engine`, `com.hatch.inbox`, `com.hatch.events`. The simulator's is `com.hatch.simulator`.

Each service folder has a one-line `CLAUDE.md` that loads its knowledge file. Edit the knowledge file, not that stub.

## Commands

Infrastructure, from the project root (needs Docker Desktop running):

```
docker compose -f infra/docker-compose.yml up -d --wait                    # Postgres on 5432, RabbitMQ on 5672 (UI on 15672, hatch / hatch), Keycloak on 8180 (see infra/keycloak/README.md), Mailpit's inbox on 8025
docker compose -f infra/docker-compose.yml --profile apps up -d --build   # plus all five services on 8080-8084, built from source
docker compose -f infra/docker-compose.yml --profile apps down            # stop everything; add -v to also wipe the data
```

Working on one service while the rest run in Compose: `docker compose -f infra/docker-compose.yml stop platform-service`, run it from the IDE, then restart the gateway pointing at it with `PLATFORM_URL=http://host.docker.internal:8081 docker compose -f infra/docker-compose.yml --profile apps up -d gateway`.

Backend, from `services/`:

```
./mvnw verify                  # build and test every module (Docker must be running: tests use Testcontainers)
./mvnw package -DskipTests     # just build the jars
node run-all.mjs               # run all five services from their jars, Ctrl+C stops them all
```

Frontend, from `frontend/`:

```
npm start                      # dev server on 4200, proxies /api and /ws to the gateway
npx ng test --watch=false      # unit tests (Vitest)
npx ng build                   # production build
```

Ports: gateway 8080, platform-service 8081, whatsapp-connector 8082, flow-engine 8083, inbox-service 8084, meta-simulator 8090, Mailpit 8025, frontend 4200. Health through the gateway: `/api/status/{gateway,platform,connector,engine,inbox}`. The app's status page is `localhost:4200/status`.

Staging server (`https://hatchbot.chat`, details in `claude-kit/features/003-staging-server/technical.md`):

```
node infra/deploy.mjs                                                                   # deploy the working tree, wait until everything is UP
ssh -i claude-kit/ssh/keys/claude_ed25519.pem claude@62.83.135.66                     # log in (the key is git-ignored)
cd ~/hatch/app/infra && docker compose --env-file ~/hatch/.env -f docker-compose.yml -f docker-compose.staging.yml --profile apps ps   # on the server
```

On the server, `~/hatch/app` is replaced on every deploy, and `~/hatch/.env` holds the staging secrets (never in git, never overwritten; missing ones are generated on deploy).

Keycloak on staging: sign-in at `https://auth.hatchbot.chat`. The admin console is only reachable through an SSH tunnel (`-L 8180:localhost:8180`, then `http://localhost:8180/admin`); details in `infra/keycloak/README.md`.

Email on staging: Keycloak sends through `smtp.gmail.com:587` as `myhatchbot@gmail.com`, with the `SMTP_*` and `MAIL_FROM` values in `~/hatch/.env` (`SMTP_PASSWORD` is the account's app password, which only I set). Mailpit still runs at `https://mail.hatchbot.chat` (user `hatch`, password `MAILPIT_PASSWORD`), and gets Hatch's email again if those lines are removed, staging is redeployed and `apply-email-settings.sh` runs again. Keycloak's email settings on an existing realm: `infra/keycloak/apply-email-settings.sh`; a new app address for the gateway client: `infra/keycloak/apply-site-address.sh`. Both as in `infra/keycloak/README.md`.

Meta simulator (`https://sim.hatchbot.chat`; details in `infra/simulator/README.md`):
- It runs on the staging server as its own compose project, with its code in `~/meta-simulator/app` and its secrets in `~/meta-simulator/.env`, so Hatch deploys don't restart it.
- To update it, copy the code over and run `infra/simulator/start.sh` there, detached, as in the README. Deploy Hatch first: its compose creates the network Caddy uses to reach the simulator.
- Staging uses it while `~/hatch/.env` has `META_GRAPH_URL=https://sim.hatchbot.chat` and `META_APP_SECRET` set to the simulator's `SIMULATOR_APP_SECRET`. To go back to Meta, restore both and redeploy.
- Until 2026-12-10 it ran on a shared server (`ahmad-claude-hatch@92.204.167.137`, key `claude-kit/ssh/keys/ahmad-claude-hatch_ed25519.pem`). Nothing of ours runs there now; only files are left in `~/meta-simulator/`. Other users run their services on that server, so if you ever log in, never stop, delete or change anything outside `~/meta-simulator/`.

Root changes on the server go in `infra/server/` scripts that I run myself. `claude` has Docker but no sudo.

If a service fails with `Unable to establish loopback connection`, start it with `-Djdk.net.unixdomain.tmpdir=<some folder outside Temp>`. `run-all.mjs` already does this, and so do the Maven tests (`argLine` in `services/pom.xml`).
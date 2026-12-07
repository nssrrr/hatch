# Progress Report 1: Architecture, Technologies and the Project Skeleton

**Project:** Hatch, a no-code chatbot automation platform for WhatsApp Business accounts
**Student:** [TODO: name and student ID]
**Supervisor:** [TODO]
**Date:** [TODO: submission date]. Covers work up to 7 December 2026.

> [TODO: check this against your department's progress report template and word limit. This draft is written in the first person, like the project's own notes. Change that if your department wants an impersonal style.]

## 1. Summary

Hatch lets a business connect its WhatsApp Business account and automate its conversations without writing code. This report covers the system's architecture, the technologies I chose and why, the skeleton (milestone 1), the main decisions so far and the difficulties I ran into.

Where things stand on 7 December 2026:

- **Milestone 1 (Skeleton) is done.** All five services build, start and talk to each other. The Angular app runs behind a gateway, and users sign in through Keycloak and work inside workspaces.
- **Milestone 2 (Live inbox) is nearly done.** A business can connect a number and receive messages (feature 004, done). Agents can reply from the inbox, see delivery and read ticks, and get live updates over a WebSocket, all within WhatsApp's 24-hour rule. All of this works on the staging server (feature 005, four slices built and checked; the feature isn't formally closed yet).
- **A staging server is running**, pulled forward from the final milestone so every slice is checked on a real HTTPS server.
- **A Meta simulator** was built as test tooling. It is the subject of Progress Report 2.

## 2. Project overview

Small businesses answer the same customer questions on WhatsApp all day. Hatch lets them automate this without developers. Once a business connects its WhatsApp Business account, it can:

- **Build chatbot flows visually**, by dragging and dropping steps.
- **Use its approved WhatsApp templates** in flows and send them from the platform.
- **Call webhooks** from a flow, to send data to its own systems.
- **Read from and write to its own database** from a flow.
- **See its WhatsApp chats live** and reply from the platform, like a shared inbox.
- **Set trigger rules** that decide when a chatbot starts (keywords, a first message, button replies).

Hatch integrates with Meta's WhatsApp Cloud API, plus the Business Management API for templates.

The product has a light, social-app feel with some gamification. Creating a bot is called "hatching" one, levels go from egg to bird, and a small bird is the mascot. Following Meta's brand rules, the product's name, logo and address never use "WhatsApp", "Whats" or "Wa".

## 3. Progress against the plan

The work is split into seven milestones, each delivered as features, and each feature as thin vertical slices that run end to end.

| # | Milestone | Status on 7 December 2026 |
|---|---|---|
| 1 | **Skeleton:** repo layout, Docker Compose, all services start, gateway routes, Angular shell, login and workspaces | Done (1 December) |
| 2 | **Live inbox:** connect a number, receive messages, show them live, reply | Nearly done: 004 done, 005's four slices working on staging |
| 3 | **Templates:** sync templates and send one from the inbox | Not started |
| 4 | **Flows:** flow builder UI, engine with basic nodes and keyword triggers | Not started (flow-engine runs as a skeleton) |
| 5 | **Integrations:** webhook node and database node | Not started |
| 6 | **Fun stuff:** gamification, dashboard, activity feed, analytics | Not started (the look and feel exists from day one) |
| 7 | **Wrap up:** hardening, tests, deployment, report | Staging server pulled forward and running |

| # | Feature | Status |
|---|---|---|
| 001 | Project skeleton | Done, 1 December |
| 002 | Login and workspaces | Done, 1 December |
| 003 | Staging server | Slices 1 to 3 done on 1 December. Left: SSH keys-only hardening |
| 004 | Connect a number and receive messages | Done, 2 to 6 December |
| 005 | Live chat and replies | All four slices built and checked on staging by 7 December. Formal close-out pending |
| 006 | Meta simulator (test tooling) | Slice 1 done on 5 December and extended during 005. Slice 2 left (see Report 2) |

## 4. Architecture

### 4.1 Overview

Hatch is built as microservices, but deliberately not many. There are five services, each with one clear job, plus a small shared module that holds only the event records. The browser and Meta's webhooks only ever talk to the gateway, through Caddy on the staging server.

```mermaid
flowchart TB
    browser["Browser<br/>Angular app"]
    meta["Meta<br/>WhatsApp Cloud API"]

    subgraph server["Staging server, Docker Compose"]
        caddy["Caddy<br/>HTTPS, serves the Angular build"]
        gateway["gateway<br/>routing, login,<br/>workspace check"]
        keycloak["Keycloak<br/>sign-in"]
        platform["platform-service"]
        inbox["inbox-service"]
        connector["whatsapp-connector<br/>calls Meta's Graph API"]
        engine["flow-engine<br/>skeleton so far"]
        mq[("RabbitMQ<br/>hatch.events")]
    end

    browser -->|"HTTPS"| caddy
    meta -->|"webhooks"| caddy
    caddy -->|"/api, /ws, /webhooks"| gateway
    caddy -->|"auth subdomain"| keycloak
    keycloak -->|"tokens"| gateway
    gateway --> platform
    gateway --> inbox
    gateway --> connector
    gateway --> engine
    inbox --- mq
    connector --- mq
    engine --- mq
```

Each of the four services has its own database (`platform`, `inbox`, `connector`, `engine`), all in one PostgreSQL container with a separate user each. whatsapp-connector is the only service that calls Meta's Graph API.

### 4.2 The services

| Service | Job | Owns | Built so far |
|---|---|---|---|
| `gateway` | Single entry point: routing, login through Keycloak, passing the user's token on, checking workspace membership. Spring Cloud Gateway. | No database. Each user's login session, which holds their tokens. | Routes, health checks, login, token relay, workspace check, WebSocket routing |
| `platform-service` | The website's data: users, workspaces, flows (the saved designs), trigger rules, gamification. | `platform` database | Users, workspaces and memberships |
| `whatsapp-connector` | The only service that talks to Meta. Webhooks in, messages out. | `connector` database: WhatsApp numbers, encrypted access tokens, later templates | Connecting a number, receiving, sending, delivery statuses, the 24-hour window |
| `flow-engine` | Runs the chatbots: matches triggers, runs flows step by step, runs webhook and database steps. | `engine` database, customers' database connections | Skeleton: starts, connects to its database and RabbitMQ, validates tokens |
| `inbox-service` | Live chat: contacts, conversation history, WebSocket updates, human takeover. | `inbox` database | Contacts, conversations, messages, replies, ticks, live updates |
| `shared-events` | Not a service. The event records (`message.received`, `message.send`, ...) shared between services. | Nothing | Message events |

A seventh module, `meta-simulator`, stands in for Meta during testing. It is not part of Hatch, and Report 2 covers it.

Three rules hold the architecture together:

- **Anything message-related goes through RabbitMQ.** Services call each other over REST only when they need an immediate answer, such as the gateway asking platform-service whether a user belongs to a workspace.
- **Each service owns its own tables.** No service reads another service's database. Each service has its own Postgres database and user, so Postgres itself refuses a service that tries.
- **No new services without a good reason.** Five services with fixed addresses need no service discovery.

### 4.3 How a message moves through the system

```
Meta → whatsapp-connector → message.received → flow-engine + inbox-service
flow-engine / inbox-service → message.send → whatsapp-connector → Meta
Angular ⇄ gateway ⇄ platform-service / inbox-service (REST + WebSocket)
```

The diagram below shows what is built today: a customer's message arriving in the inbox, and an agent's reply going back with its delivery ticks.

```mermaid
sequenceDiagram
    participant C as Customer's phone
    participant M as Meta
    participant W as whatsapp-<br/>connector
    participant Q as RabbitMQ
    participant I as inbox-service
    participant B as Agent's browser

    C->>M: sends a message
    M->>W: webhook, signed with Hatch's app secret
    W->>W: check the signature, drop duplicates, find the workspace that owns the number
    W->>Q: message.received
    W-->>M: 200
    Note over Q: flow-engine will also listen here (milestone 4)
    Q->>I: message.received
    I->>I: store the contact, conversation and message in that workspace
    I-->>B: WebSocket: the ID of the conversation that changed
    B->>I: reload that conversation over REST, through the gateway
    B->>I: reply, with an ID the browser picked
    I->>I: refuse if the 24-hour window has closed, else store it as sending
    I->>Q: message.send
    Q->>W: message.send
    W->>M: Graph API send
    M-->>W: Meta's message ID (wamid)
    W->>Q: message.sent
    Q->>I: one tick
    M->>W: status webhooks: delivered, read
    W->>Q: message.status
    Q->>I: the ticks move forward
```

### 4.4 Login, workspaces and multi-tenancy

**Login.** Keycloak (OAuth2 / OpenID Connect) handles sign-up and sign-in, and offers password resets, Google and Microsoft sign-in and two-factor authentication, so Hatch builds none of it. Today it uses email and password only. The gateway is the OAuth2 client and keeps the tokens in its session. The browser only gets an HttpOnly session cookie, plus a CSRF cookie that Angular echoes on changing requests, so tokens never reach JavaScript. The gateway passes the user's access token on to the services ("token relay"), and each service checks it as an OAuth2 resource server: signature, issuer and expiry.

**Workspaces.** A workspace is a tenant: one business. Keycloak knows who a user is. platform-service owns workspaces and who belongs to which. Every customer table has a `workspace_id` column, marked with Hibernate's `@TenantId`. Hibernate then adds the workspace filter to every query and sets it on every insert, so scoping can't be forgotten in one query.

```mermaid
sequenceDiagram
    participant B as Browser
    participant G as gateway
    participant K as Keycloak
    participant P as platform-service
    participant S as Any service

    B->>G: GET /api/auth/login/keycloak
    G-->>B: redirect to Keycloak (code flow with PKCE)
    B->>K: sign in
    K-->>B: redirect back to the gateway with a code
    B->>G: /api/auth/callback/keycloak
    G->>K: exchange the code for tokens, server to server
    G-->>B: HttpOnly session cookie and CSRF cookie, never the tokens
    B->>G: API call with the cookie and X-Workspace-Id
    G->>P: is this user a member? (with the user's token, confirmed answers cached 60 s)
    P-->>G: member, or 404
    G->>S: forward, with the user's access token
    S->>S: validate the token, scope every query to the workspace
```

How the current workspace is checked:

1. The Angular app sends the current workspace as an `X-Workspace-Id` header.
2. Before forwarding, the gateway asks platform-service whether the user belongs to it, and answers 403 if not. Only confirmed memberships are cached, for 60 seconds. Refusals are asked again every time, so a newly added member gets in straight away.
3. On paths that aren't workspace-scoped, the gateway removes the header. So a service can trust the header whenever it sees it.
4. Each service turns the header into Hibernate's tenant. Without one, it uses an all-zero "no workspace" value, so workspace data reads as empty instead of leaking.

Background work, such as a RabbitMQ listener, has no web request and no header. It runs inside `WorkspaceScope`, a Java 25 `ScopedValue` that the tenant resolver checks first. Incoming webhooks are the one place where the workspace isn't known yet (which workspace owns this phone number?). That lookup is the only read across workspaces in the system: a native query whose name ends in `AcrossWorkspaces`, called from one class.

### 4.5 Rules every service follows

| Rule | How it is enforced so far |
|---|---|
| **24-hour window.** Free-form messages can only be sent within 24 hours of the customer's last message. After that, only approved templates. | inbox-service refuses a reply outside the window (409), and the reply box shows how long is left. whatsapp-connector keeps its own record of each customer's window and refuses too, because bots (milestone 4) will send without going through the inbox. |
| **Workspaces.** One customer must never see another customer's data. | `@TenantId` on every customer table, the gateway's membership check, and tests that prove another workspace's rows can't be read, not even by ID. |
| **Secrets.** WhatsApp tokens and customers' database credentials are encrypted at rest, never logged, never sent to the frontend. | Access tokens are encrypted with AES-256-GCM in the connector. The key lives only in the server's `.env`. No secret has a default value anywhere in the code, so a missing one fails loudly instead of falling back to a value from git. |
| **Duplicates.** Meta and RabbitMQ can both deliver the same thing twice. | The connector records each webhook message it processed. The browser picks each reply's ID, so a double click or retry is the same message, and each step dedupes on it. Delivery statuses only ever move forward. |

### 4.6 Deployment

Staging runs on one VPS with the same Docker Compose files as local development, plus a staging override.

```mermaid
flowchart TB
    dev["My laptop<br/>code and automated tests"]
    users["Browsers and Meta"]

    subgraph vps["VPS: Debian 13, 4 vCPU, 8 GB"]
        fw["nftables firewall<br/>only 22, 80, 443 in"]
        caddy["Caddy<br/>only container with published ports<br/>Let's Encrypt certificate"]
        app["Compose network<br/>gateway, four services, Keycloak,<br/>PostgreSQL, RabbitMQ"]
        env[("Server-only .env<br/>secrets generated on the server")]
        fw --> caddy --> app
        env -.-> app
    end

    dev -->|"node infra/deploy.mjs<br/>tarball over SSH"| fw
    users -->|"HTTPS<br/>sslip.io address"| fw
```

- **Caddy** gets a Let's Encrypt certificate automatically, serves the Angular production build, and forwards `/api`, `/ws` and `/webhooks` to the gateway. Everything is on one origin, so there's no CORS. Caddy is the only container that publishes ports, because Docker's port rules bypass the host firewall.
- **The address** is an `sslip.io` hostname built from the server's IP, until there's a real domain. Switching is one line.
- **Deploying** is one command, `node infra/deploy.mjs`. It sends the files git knows about (never ignored ones like keys or `.env`) as a tarball over SSH. The server builds the images, restarts Compose, and the script waits until every service's health check says `UP`. A full deploy of all images takes about two minutes.
- **Secrets** are generated on the server the first time they're needed and never leave it.
- **Keycloak** has its own subdomain. Its admin console is only reachable through an SSH tunnel.

## 5. Technologies used

| Area | Technology | Why |
|---|---|---|
| Backend language | Java 25 | The latest LTS, so the project stays on a supported version for its whole life. Its `ScopedValue` turned out useful for workspace scoping in background work. |
| Backend framework | Spring Boot 4.2 (Spring Framework 7) | The standard for Java services. Security, JPA, AMQP, WebSocket and Actuator all come from one ecosystem. |
| Gateway | Spring Cloud Gateway 2026.0, reactive (WebFlux) | Handles WebSocket routing for the live inbox, and acts as the OAuth2 client with token relay. |
| Build | Maven multi-module with the Maven wrapper | One parent POM holds the versions. One command builds and tests everything, and nobody has to install Maven. |
| Database | PostgreSQL 18, one database and user per service, Flyway migrations | Reliable and well known. Separate databases make "no service reads another's data" a rule Postgres enforces. |
| Persistence and tenancy | Hibernate (JPA) with `@TenantId` | Workspace filtering on every query and insert, without writing it by hand. |
| Messaging | RabbitMQ 4, one topic exchange `hatch.events` | Decouples receiving and sending from the services that react. Durable queues, retries and dead-letter queues. |
| Identity | Keycloak 26.8 (OAuth2 / OpenID Connect) | Sign-up, login, resets and later social login and two-factor, without building any of it. |
| Frontend | Angular 22: standalone components, signals, built-in control flow. SCSS with design tokens (CSS variables), dark mode | Modern Angular with no NgRx. Hand-made SVG icons and mascot, so no UI library decides the look before the main screens exist. |
| Live updates | Plain WebSocket (`/ws/inbox`) | Pushes "this conversation changed" to the browser, which then reloads it over REST. |
| Containers | Docker and Docker Compose, one parameterised Dockerfile for all services | The same Compose files run locally and on staging. |
| Proxy and HTTPS | Caddy 2 | Automatic HTTPS, serves the frontend, and is the single published entry point. |
| Hosting | One VPS (Debian 13) | The cheapest real public HTTPS address, which Meta needs for webhooks. |
| Testing | JUnit 5, Testcontainers (real Postgres and RabbitMQ), Spring test slices; Vitest for Angular | Tests run against real infrastructure in throwaway containers. |
| External APIs | Meta WhatsApp Cloud API (Graph API and webhooks); Business Management API for templates (milestone 3) | What Hatch integrates with. |
| Development tooling | Claude Code with a project kit (section 7), a principles-checking hook, Prettier set never to wrap lines | Keeps the code style consistent and the project documented as it's built. |

## 6. The skeleton (milestone 1)

### 6.1 Feature 001: project skeleton

The goal was a foundation every later feature could build on, without each one having to solve "how does this even run". It was built in four slices, each runnable on its own:

| Slice | What it delivered | How it was checked |
|---|---|---|
| 1. Backbone | Git repo, Maven multi-module build, `shared-events`, the five services on their ports, gateway routes | Each service's health returns `UP` through the gateway |
| 2. Angular shell | Layout with navigation, light and dark themes, placeholder pages with the mascot, a status page | Five green status cards in the browser |
| 3. Postgres and RabbitMQ | Compose file, one database per service, the `hatch.events` exchange, health including the database and RabbitMQ | Stopping Postgres turns the cards red. Starting it again turns them green without restarting anything |
| 4. Everything in Compose | One Dockerfile for all services, a Compose profile to run any service I'm not working on | `docker compose --profile apps up` brings everything up healthy |

The status page shows the platform's health in the product's style: each part of the platform is an egg in a nest. A running service is a hatched chick, an egg rocks while it's being checked, and a cracked egg means the service isn't responding. The app also works on phones, where the side navigation becomes a bottom tab bar.

[TODO: add screenshots of the status page and the app shell, in light and dark mode.]

### 6.2 Feature 002: login and workspaces

Also part of milestone 1, built in five slices:

1. **Keycloak running** in Compose with its own database and the `hatch` realm imported from a JSON file kept in git.
2. **Sign in through the gateway:** OAuth2 client, session cookie, CSRF, token relay, 401 for API calls without a session (the Angular app decides when to go to login).
3. **Users and workspaces:** the first sign-in creates the user and a personal workspace ("Ahmad's workspace"), safely if called twice.
4. **Current workspace on every request:** the header, the gateway's membership check with its cache, the Hibernate tenant resolver, and a workspace menu.
5. **Login on staging:** Keycloak behind Caddy on its own subdomain over HTTPS. This slice was moved earlier once I decided to check every slice on the server (section 7).

On staging, a tampered workspace header gets 403, a malformed one gets 400, and my own workspace passes the check. I signed up on staging myself on 1 December, and the database then held exactly one user and one workspace.

### 6.3 Feature 003: the staging server

Originally part of milestone 7, the staging server was pulled forward for three reasons: Meta only sends messages to a public HTTPS address, which a laptop doesn't have, so milestone 2 needed it; my supervisor can open Hatch from anywhere without my laptop being on; and deploying from day one removes the end-of-project rush and the "works on my machine" risk. Slices 1 to 3 (a locked-down server with Docker, HTTPS through Caddy, Hatch deployed with one command) were done on 1 December. The first deploy took 123 seconds including building all images on the server, and the whole stack used 2.0 GB of the server's 7.8 GB of RAM. Slice 4, allowing SSH keys only, is still to do.

## 7. Development approach

I'm building Hatch alone, part time, next to a full-time job, so the process is designed to keep sessions short and keep momentum.

- **Thin vertical slices.** Every slice runs end to end and can be shown to someone. Features are planned as a list of slices, each with its own check.
- **A fixed feature pipeline.** A feature starts with two documents: a technical one (plan, implementation notes, problems faced, bugs fixed, testing) and a product one (the problem, user stories, out of scope, how we'll know it works). Problems and bugs are logged as they happen, not at the end. Real decisions go into a decisions log with the reasons and the alternatives. These documents are the sources for this report.
- **Code principles.** No nesting, no `else`, no wrapped lines, few interfaces, short call chains, fail loudly with a message that names the ID involved, and the same names for things everywhere (Flow, Contact, Template). A hook checks the mechanical rules after every file edit. At the end of each feature, a separate review pass checks readability. At the end of 001 it found four issues and one bug, and at the end of 002 thirteen issues and one test bug, all fixed.
- **AI-assisted development.** I build Hatch with Claude Code (an AI coding assistant), guided by a project kit: my principles, a knowledge file per service, the feature documents and the decisions log. I make the decisions and approve each feature plan before code is written.
- **Checked on the server, not my laptop.** Code is written and the automated tests run locally. Each slice is then deployed to staging and checked there, behind HTTPS, Caddy and the firewall, so problems show up where the system actually runs.

> [TODO: check your university's policy on declaring AI tools, and adjust this section to match.]

## 8. Key decisions

All decisions are logged with dates in `claude-kit/decisions.md`. The main ones so far:

### 8.1 Foundations

| Decision | Why | Considered instead |
|---|---|---|
| Java 25 | The latest LTS. Spring Boot 4.2 supports it. | Java 21, which was already installed |
| Maven multi-module with one parent POM | Versions in one place, one command for everything, easy use of `shared-events` | A separate Maven project per service, duplicating config five times |
| No service discovery | Five services with known addresses don't need it. One less thing to run and debug. Revisit if a service ever runs as more than one instance. | Eureka, Consul |
| One Postgres container, one database and user per service | Postgres enforces "no service reads another's database". One container keeps the setup light. | A container per service (heavy on a laptop); one database with schemas (too easy to cross the line) |
| Reactive Spring Cloud Gateway | Good WebSocket support for the live inbox. The gateway has no business logic, so being reactive doesn't spread to the rest of the code. | The Spring MVC gateway |
| SCSS design tokens, no UI library yet | A component library would decide the look before we know what the flow builder and inbox need | Tailwind, Angular Material (not ruled out later) |
| Every backend path the frontend calls starts with `/api` (or `/ws`) | Frontend routes and backend paths can never collide. This came from a real bug (section 9.2). Login endpoints moved under `/api/auth` for the same reason. | Spring Security's default login paths |

### 8.2 Security and multi-tenancy

| Decision | Why | Considered instead |
|---|---|---|
| Keycloak for login, with the gateway as the OAuth2 client | Standard, keeps tokens out of the browser, and saves weeks of authentication work that isn't what this project is about. Cost: one more container, about 0.5 to 1 GB of RAM. | My own JWT login (the original plan); Google-only sign-in; Spring Authorization Server |
| Shared database with `@TenantId` | Scoping by workspace can't be forgotten in one query. Migrations run once, not once per customer. | A schema or a database per tenant: stronger isolation, but overkill here |
| The gateway checks workspace membership, caching confirmed answers for 60 seconds | One place to get right. Services stay simple, and memberships stay in platform-service. Known limit: a removed member keeps access for up to 60 seconds. | Memberships as a claim in the token (Keycloak would need to know about workspaces, and tokens go stale); every service checking for itself |
| Background work gets its workspace from `WorkspaceScope`; the only cross-workspace read is one named native query | A `ScopedValue` can't leak into the next message the way a forgotten `ThreadLocal` could | Passing the workspace to every repository method by hand; turning the tenant filter off for listeners |
| WhatsApp access tokens encrypted with AES-256-GCM, key only in the server's `.env` | A database dump or backup alone gives nothing away. GCM also detects a tampered value. Cost: losing the key means reconnecting every number. | Postgres `pgcrypto` (the key would travel with every query); a key per workspace; Vault or a cloud KMS (a new service) |

### 8.3 Infrastructure

| Decision | Why | Considered instead |
|---|---|---|
| Staging on one VPS with Docker Compose and Caddy | The cheapest setup that gives a real public HTTPS address, which Meta needs, reusing what already runs locally | Kubernetes (far too much for one server); nginx with certbot; a tunnel from my laptop (not always on) |
| Deploy by streaming the working tree over SSH and building on the server | One command, no registry, no CI to set up yet, and work in progress can be deployed without committing | Building locally and pushing to a registry (a better fit once there's CI); `git pull` on the server |
| Databases created by an idempotent setup step on every start | Postgres' init scripts only run on a brand-new volume. Now adding a database is one line, on existing local and staging data. | Manual steps, or wiping data |
| Run and check every slice on staging, not my laptop | Every slice is proven where it will run. My laptop stays light. | Keeping everything local and deploying only finished features (problems found late) |
| Root changes on the server are mine, from scripts I read first; the deploy user only gets Docker | I see and approve every root-level change on a server I pay for | Passwordless sudo |

### 8.4 Messaging and WhatsApp

| Decision | Why | Considered instead |
|---|---|---|
| One Meta app for all of Hatch | It's how Meta's Tech Provider model works, and it works without business verification | One Meta app per customer (customers would need developer accounts and app review) |
| A WhatsApp number belongs to exactly one workspace, enforced by a unique key | Meta sends a number's messages to one webhook, so the connector must know the single workspace they belong to. The database key holds even when two requests race. | A cross-workspace lookup before inserting |
| Contacts live in inbox-service, unique per workspace on the customer's WhatsApp ID | The same person messaging two businesses is two contacts, so nothing is shared between customers | (Open question: Meta is adding a new kind of user ID next to the phone-based one) |
| Messages ordered by Meta's timestamp, ties broken by when Hatch stored them | Meta's timestamps are whole seconds, so quick messages tie (seen on staging) | Arrival time alone (wrong when Meta delivers late); a random UUID; a sequence |
| The browser picks each reply's ID, and every step dedupes on it | Double clicks, retried requests and RabbitMQ redeliveries all happen. A customer must never get the same reply twice. | A server-made ID (a retried request can't tell it's a retry); an outbox table |
| Meta's refusals fail a reply at once; only our own failures are retried | A refused message would just be refused again, and the agent needs to see why straight away | Retrying everything (the bubble stuck on "sending") |
| The connector keeps its own 24-hour window per customer | It's the one place every outgoing message passes through, including bots later | Checking only in the inbox |
| The inbox WebSocket sends conversation IDs only | The browser reloads over REST, where token and membership are checked again, so a stale socket leaks nothing | STOMP topics; server-sent events; pushing whole messages |

## 9. Difficulties and how I resolved them

### 9.1 Java services wouldn't start on my Windows machine

Every service failed at startup with `Unable to establish loopback connection`. Java's NIO opens an internal Unix-domain socket file in the Windows Temp folder, and that failed on this machine. Unit tests passed because they don't open real sockets, which hid the problem at first. I fixed it by pointing `-Djdk.net.unixdomain.tmpdir` at a folder inside the project, both in the run script and in the Maven test configuration. The Maven setting needed quotes, because the space in my Windows user name split the path.

### 9.2 Reloading a page showed a backend error

Opening `/status` directly showed a Spring error page instead of the app, because the dev proxy forwarded every path starting with `/status` to the gateway, including the Angular page of the same name. All backend paths moved under `/api`, and the proxy now forwards only `/api` and `/ws`. This became a project-wide rule (section 8.1).

### 9.3 Health checks hung for 30 seconds when the database was down

With Postgres stopped, each health check took 30 seconds to fail, and the status page polls every 5 seconds, so checks piled up. The cause was the connection pool's default 30-second timeout. It's now 5 seconds in every service, and the frontend counts a check as failed after 4 seconds. The status page now reacts within one refresh.

### 9.4 Keycloak had two addresses

Inside Docker, services reach Keycloak at an internal address, while browsers use the public one. But a token's issuer must match what the services expect, and Spring's automatic configuration failed its own issuer check. I set Keycloak's hostname to the public URL while letting back-channel calls use internal addresses, and built the gateway's Keycloak client registration by hand. Browser-facing URLs use the public address, server-to-server calls use the internal one, and tokens are always checked against the public issuer.

### 9.5 Keycloak used 1.8 GB of memory on staging

After the first deploy, Keycloak used 1.78 GB, more than all five Hatch services together. Java sizes its heap from the memory it can see, and with no container limit it saw the whole server. A 1.5 GB limit brought it down to about 490 MB, and the server's total use fell from 3.9 GB to 2.6 GB. Lesson: every Java container gets a memory limit.

### 9.6 Adding a database to an existing volume

Postgres only runs its init scripts on a brand-new volume, but the local and staging volumes already existed when Keycloak needed its own database. I replaced the init script with a one-shot setup container that runs on every start and only creates what's missing. Services and Keycloak wait for it to finish.

### 9.7 Very new framework versions

Spring Boot 4.2 and Spring Cloud 2026.0 are recent, so there are fewer examples around. Some starters were renamed, test annotations moved packages, and the gateway no longer gets a shared `WebClient.Builder` bean, which broke every gateway test at once. I used the new starter names and packages, and built the `WebClient` directly instead of adding a module just to get the builder back.

### 9.8 Windows tools gave misleading results about the server

Three tooling problems cost time while setting up staging:

- Port 80 looked open from home before anything listened on it, because something on my local network answers outgoing port 80 connections itself. I checked what the server listens on instead.
- `curl` in Git Bash hung on HTTPS to the server, because its Windows TLS library mishandles a TLS 1.3 message. Node and browsers worked, so I check HTTPS with those.
- Git Bash rewrote paths meant for inside containers into Windows paths. Setting `MSYS_NO_PATHCONV=1` stops it.

### 9.9 Deploys that didn't fully take effect

- **Old frontend in the browser.** Browsers kept running the previous deploy's JavaScript, because Caddy served `index.html` without a `Cache-Control` header and browsers cached it on their own. Caddy now sends `Cache-Control: no-cache`, so browsers revalidate and get a cheap 304 when nothing changed.
- **Caddy config not updating.** A changed Caddyfile never reached the running Caddy, because each deploy replaces the folder, and a bind-mounted file stays the old (deleted) file. The deploy now always recreates Caddy, at the cost of about a second of downtime.

### 9.10 The gateway called the wrong services after a deploy

After one deploy, two services were unreachable through the gateway even though all containers were healthy. The redeploy had swapped their internal IP addresses, and the gateway's network client cached Docker's DNS answers for 10 minutes. I capped the gateway's DNS cache at 5 seconds and proved the fix on staging by forcing an address change on purpose.

### 9.11 Getting real messages from Meta

Setting up Meta caused three separate problems in milestone 2:

- It first looked as if nothing could be sent without business verification. In fact verification is optional, and the real gaps were a missing access token and an unpublished app.
- I set the webhook up on Meta's test copy of the app, which can never receive real messages and has its own app secret.
- With the main app published and its webhook verified, messages still didn't arrive. Meta only sends a business account's events to apps subscribed to that account, which is a separate API call. Connecting a number in Hatch now makes that call.

These problems, and the fact that Meta's test number only reaches five registered phones, led to building the Meta simulator (Report 2).

### 9.12 A crash looked like a forged webhook

Before the app secret was set on staging, every webhook got 401, the same answer as a bad signature. The connector threw an error, Tomcat forwarded it to its error page, and Spring Security refused that error page because webhooks carry no token, hiding the real 500. The connector now lets error pages through, and a test that starts a real server checks for the 500.

## 10. Testing so far

- **Backend:** JUnit 5 with Testcontainers, so tests run against real PostgreSQL and RabbitMQ in throwaway containers. `./mvnw verify` builds and tests every module.
- **Frontend:** Angular's default setup with Vitest.
- **Style:** tests check behaviour, not implementation, and are named like sentences (`startsFlowWhenKeywordMatches`).
- **By hand on staging:** every slice has a written check that is run on the staging server before it's ticked off.

Some tests that matter most for the architecture:

- `WorkspaceTenancyTests`: each workspace sees only its own rows, new rows get the current workspace, and loading another workspace's row by ID returns nothing.
- `WorkspaceMembershipFilterTests`: members pass, non-members get 403, malformed IDs get 400, the cache expires after 60 seconds, and a failing platform-service is an error, never "not a member".
- `LoginTests`: API calls without a session get 401, login redirects to Keycloak with PKCE, logout without a CSRF token is refused.
- The status page tests use fake timers to prove a service that doesn't answer within 4 seconds is shown as down.

| When | Backend tests | Frontend tests |
|---|---|---|
| End of 001 (1 December) | 6 | 6 |
| End of 002 (1 December) | 39 | 22 |
| Latest recorded, 005 slice 4 (7 December) | inbox-service 32, gateway 21, whatsapp-connector 44, meta-simulator 29, plus platform-service and flow-engine | 64 |

[TODO: run `./mvnw verify` and `npx ng test --watch=false` before submitting, and put the current totals here.]

## 11. Risks and known limits

- **The membership cache:** a removed member keeps access for up to 60 seconds.
- **A reply sent twice:** WhatsApp's API has no idempotency key. If the connector's database commit fails just after Meta accepted a message, a retry sends it again. That needs a database failure in a window of milliseconds, so I accept it.
- **Staging has no backups or monitoring yet.** No real customer data goes there until it does.
- **The server's deploy user is in the `docker` group,** which is root-equivalent. Keeping root changes in reviewed scripts makes them deliberate rather than impossible.
- **Two first sign-ins at the same instant** (say, two tabs) can fail once on a unique key. A retry works.

## 12. Next steps

1. Close feature 005 (review, tests, documents), which completes milestone 2: the first real demo.
2. Finish the staging server: SSH keys only, then backups and monitoring before any real data.
3. Meta simulator slice 2: state that survives restarts, and Meta's awkward behaviour on demand (Report 2).
4. Milestone 3, templates: sync a business's approved templates and send one from the inbox, which also reopens a chat outside the 24-hour window.
5. Milestone 4, flows: the visual flow builder and the engine with basic nodes and keyword triggers.
6. Then integrations (webhook and database nodes), gamification and the dashboard, and the wrap-up.

[TODO: add your planned dates for each milestone, if the template asks for a timeline or Gantt chart.]

## Sources

Kit files this report was built from:

- `CLAUDE.md` (project, stack, architecture, rules, design)
- `claude-kit/features/board.md`
- `claude-kit/decisions.md`
- `claude-kit/features/001-project-skeleton/technical.md` and `product.md`
- `claude-kit/features/002-login-and-workspaces/technical.md`
- `claude-kit/features/003-staging-server/technical.md`
- `claude-kit/features/004-connect-and-receive/technical.md` and `product.md`
- `claude-kit/features/005-live-chat-and-replies/technical.md`
- `claude-kit/features/006-meta-simulator/technical.md`
- `claude-kit/knowledge/gateway.md`, `claude-kit/knowledge/flow-engine.md`

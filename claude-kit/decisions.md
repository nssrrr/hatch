# Decisions

A short log of the real decisions on this project: what we picked and why. Newest at the bottom. Feature docs link here.

Format for a new entry:

```
## YYYY-MM-DD: <the decision>
- Why.
- What else we considered.
```

## 2026-11-30: The project is called Hatch

- Short and friendly, and it fits the social, slightly gamified feel.
- It gives the product a theme for free: you "hatch" a bot, levels go from egg to bird, and a bird is the mascot.
- I avoided "WhatsApp", "Whats" and "Wa" in the name because Meta's brand rules don't allow third-party products to use them.
- Other options I considered: Bubbl, Parrot, Replyo, Loopin, Chatterbox.

## 2026-11-30: A Claude kit drives how the project is built

- Everything Claude needs lives in `claude-kit/`: my code principles, a knowledge file per service, two docs per feature (technical and product), and this log.
- Features go through a fixed pipeline: `/feature-start`, build in slices, then `/feature-done`, with `/bugfix` for bugs along the way.
- A hook checks every Java and TypeScript edit against my code principles, so the style holds without me having to police it.
- Why: I'm building this alone, part time, next to a full-time job. Writing things down as I go keeps sessions short and lets me pick up where I left off. It also gives me the raw material for the report: requirements from the product docs, implementation and challenges from the technical docs, and design reasoning from this log.

## 2026-12-01: Java 25

- It's the latest LTS, so the project starts on the newest supported version and stays supported for its whole life.
- Spring Boot 4.2 supports it.
- Considered: Java 21, which was already installed. Saving one install wasn't worth starting on an older LTS.

## 2026-12-01: Maven multi-module with one parent POM

- `services/pom.xml` is the parent for `shared-events` and the five services. It holds the Spring Boot parent, the Spring Cloud BOM and the Java version in one place.
- One command builds and tests everything, and each service still runs on its own.
- The Maven wrapper means nobody has to install Maven.
- Considered: a separate Maven project per service. That duplicates config in five places and makes `shared-events` harder to use.

## 2026-12-01: No service discovery

- The gateway routes to fixed addresses: `localhost:<port>` locally, service names inside Docker Compose.
- Five services with known addresses don't need Eureka or Consul. It would be one more thing to run and debug.
- Revisit if we ever run more than one instance of a service.

## 2026-12-01: One Postgres container, one database per service

- Each service gets its own database and user, so "no service reads another service's database" is enforced by Postgres, not just by discipline.
- One container keeps local setup light.
- Considered: a container per service (heavier on a laptop for no real gain), or one shared database with schemas (too easy to cross the line).

## 2026-12-01: Reactive Spring Cloud Gateway

- The inbox needs WebSocket routing, which the reactive (WebFlux) gateway supports well.
- The gateway has no business logic, so being reactive doesn't leak into the rest of the code.
- Considered: the Spring MVC gateway, which is simpler but a worse fit for WebSockets.

## 2026-12-01: SCSS with design tokens, no UI library yet

- Colours, radii and fonts are CSS variables in `frontend/src/styles.scss`, with a dark set under `[data-theme='dark']`. Each colour has a meaning: yolk is the brand and actions, robin means healthy, ember means something is wrong.
- Icons and the mascot are hand-made inline SVGs, so there are no icon or UI library dependencies yet.
- Fonts are Bricolage Grotesque for headings and Figtree for text, from Google Fonts.
- Why: the shell only needs a layout, navigation and a few states. A component library would decide the look for us before we know what the flow builder and inbox need. Revisit when building the first real form-heavy screen (login or settings).
- Considered: Tailwind, and Angular Material. Neither is ruled out for later.

## 2026-12-01: All backend paths the frontend calls start with /api

- Health checks moved from `/status/<service>` to `/api/status/<service>`.
- The dev proxy forwards only `/api` and `/ws`, so Angular routes like `/status` can never collide with backend paths.

## 2026-12-01: Keycloak for login, with the gateway as the OAuth2 client

- Keycloak (OAuth2 / OpenID Connect) runs in Docker Compose, with its own database in the shared Postgres container. It handles sign-up, login, password reset, email verification, Google and Microsoft sign-in, and two-factor auth, so we don't build any of that.
- The gateway is the OAuth2 client (authorization code flow) and keeps the tokens in its session. The browser only gets an HttpOnly session cookie. The gateway relays the access token to services, and each service validates it as an OAuth2 resource server.
- Keycloak knows who a user is. platform-service owns workspaces and who belongs to which. Tenancy stays out of Keycloak.
- Why: it's the standard way to do this, it keeps tokens out of the browser (matching "no secrets in the frontend"), and it saves weeks of auth work that isn't what this project is about.
- Considered: our own JWT login in platform-service (the original plan: we'd build and secure passwords, resets and verification ourselves). Google-only sign-in at the gateway (lighter, but we'd still need email and password accounts). Spring Authorization Server (we'd be writing an auth server).
- Cost: one more container in Compose, roughly 0.5 to 1 GB of RAM. It isn't a Hatch service.

## 2026-12-01: Multi-tenancy with a shared database and Hibernate @TenantId

- A workspace is a tenant. Each service keeps one database, and every customer table has a `workspace_id` column.
- The column is marked with Hibernate's `@TenantId`, so Hibernate adds the workspace filter to every query and sets it on every insert. Scoping by workspace can't be forgotten.
- The current workspace comes with each request, and is checked against the user's memberships before any data is touched. Exactly where that check lives gets decided in 002.
- Considered: a schema or a database per tenant. Stronger isolation, but every migration runs once per customer, and connection pools multiply. Overkill for this project.

## 2026-12-01: Staging on one VPS with Docker Compose and Caddy

- Staging runs on a netcup VPS (Debian 13, 4 vCPU, 8 GB) with the same Compose files as local development, plus `infra/docker-compose.staging.yml`.
- Caddy sits in front: automatic Let's Encrypt HTTPS, and later the Angular build plus a reverse proxy to the gateway. It's the only container that publishes ports, because Docker's port rules bypass the host firewall.
- The address is `62-83-135-66.sslip.io` until there's a real domain. Switching is one line (`SITE_ADDRESS`).
- Why: it's the cheapest setup that gives a real public HTTPS address, which Meta needs for webhooks, and it reuses what we already run locally.
- Considered: Kubernetes (far too much for one VPS), nginx with certbot (more moving parts than Caddy), and a tunnel from my laptop (not always on).

## 2026-12-01: Deploy by streaming the working tree over SSH and building on the server

- `node infra/deploy.mjs` sends the files git knows about (committed or not, never ignored ones) as a tarball over SSH. The server builds the images and restarts Compose, then the script waits until the status API says everything is `UP`.
- Secrets are generated on the server once, into `~/hatch/.env`, and never leave it.
- Why: one command, no registry account, no CI to set up yet, and I can deploy work in progress without committing it. With 4 vCPUs, the server builds all six images in about two minutes.
- Considered: building locally and pushing to a registry (more setup, and a better fit for CI later); `git pull` on the server (needs commits and repo access from the server).

## 2026-12-01: The gateway checks workspace membership, with a 60-second cache

- The SPA sends the current workspace as `X-Workspace-Id`. Before forwarding, the gateway asks platform-service (`GET /internal/memberships`, with the user's token) whether the user belongs to it, and returns 403 if not. Only confirmed memberships are cached, for 60 seconds; refusals are asked again each time, so a newly added member gets in straight away. On paths that aren't workspace-scoped the gateway removes the header, so services can trust it whenever they see it.
- Services read the workspace from that header, which only the gateway can reach them with, and turn it into Hibernate's `@TenantId` filter.
- Why: one place to get right, services stay simple, and memberships stay in platform-service where they belong.
- Considered: memberships as a claim in the Keycloak token (Keycloak would have to know about workspaces, and tokens go stale when membership changes); every service checking for itself (every service calling platform-service on every request).
- Known limit: a removed member keeps access for up to 60 seconds.

## 2026-12-01: Login endpoints live under /api/auth

- The gateway's OAuth2 endpoints are `/api/auth/login`, `/api/auth/callback/keycloak` and `/api/auth/logout`, instead of Spring's defaults (`/oauth2/**`, `/login/**`, `/logout`).
- Why: it keeps the rule that the frontend only ever forwards `/api` and `/ws` (the dev proxy and Caddy), so login can't collide with Angular routes.

## 2026-12-01: Databases are created by an idempotent setup step on every start

- `infra/postgres/setup.sh` runs in a one-shot `postgres-setup` container on every `docker compose up`. It creates any missing user and database, sets passwords from the environment, and revokes public access. Services and Keycloak wait for it to finish.
- Why: the old init script only ran on a brand-new volume, so adding Keycloak's database to the existing local and staging volumes would have meant manual steps or wiping data. Now adding a database is one line, and rotating a password is an env change plus a restart.
- Replaces: `infra/postgres/init/01-databases.sh`.

## 2026-12-01: Hatch runs and gets checked on the staging server, not my laptop

- Code is written locally, and the automated tests run locally (Testcontainers starts its own throwaway containers). Each slice is then deployed with `node infra/deploy.mjs` and checked on `https://62-83-135-66.sslip.io`.
- The local Compose stack isn't kept running. Docker Desktop on my laptop is only for the tests.
- Why: it keeps my laptop light, and every slice gets proven where it will actually run, behind HTTPS, Caddy and the firewall, instead of only on localhost.
- Consequence: 002's slice 5 (Keycloak on staging) moves up, so login works on the server for slices 3 and 4.
- Considered: running the tests on the server too (needs a Java build setup there); keeping everything local and deploying only finished features (problems found late).

## 2026-12-01: On the staging server, root work is mine and `claude` only gets Docker

- I run everything that needs root myself, from scripts in `infra/server/` that I can read first. The `claude` user gets no sudo, only the `docker` group, which is what deploying needs.
- Why: I want to see and approve every root-level change on a server I pay for.
- Known limit: the `docker` group is root-equivalent, so this keeps root changes deliberate rather than impossible. The key stays out of git and should move out of OneDrive.
- Considered: passwordless sudo for `claude` (faster, but no review step).

## 2026-12-02: One Meta app for all of Hatch; its app secret and verify token are platform secrets

- Hatch has one Meta developer app (mine). Every connected WhatsApp Business Account subscribes to it, so Meta sends every customer's webhooks to one URL, `/webhooks/meta` on the connector.
- The app secret (to check `X-Hub-Signature-256`) and the webhook verify token belong to Hatch, not to a workspace. They live in the server's `~/hatch/.env` as `META_APP_SECRET` and `META_VERIFY_TOKEN`. The verify token is generated on deploy; I add the app secret myself.
- Neither has a default anywhere in the code or Compose files. If one is missing, the connector refuses every webhook with an error that names it. A default in git would let anyone forge signed webhooks.
- Why: it's how Meta's Tech Provider model works, and it's the only setup that works without business verification today.
- Considered: one Meta app per customer (customers would need developer accounts and their own app review, which isn't realistic for a no-code product).

## 2026-12-02: The privacy policy is a static page, not an Angular route

- `frontend/public/privacy.html` is served as-is at `/privacy.html`.
- Why: Meta needs a privacy policy URL before the app can be published, and its crawler doesn't run JavaScript, so an Angular route would look empty to it. A static page also loads without login and without the API.

## 2026-12-03: WhatsApp access tokens are encrypted with AES-256-GCM, with the key in the server's `.env`

- whatsapp-connector encrypts each access token before saving it (`TokenCipher`). Each value gets a random IV, and GCM also catches a stored value that was tampered with. The key is `HATCH_ENCRYPTION_KEY`, 32 random bytes generated into `~/hatch/.env` on the first deploy. It's never in git or the database.
- Tokens never leave the connector: no API response carries them, not even encrypted, and they're never logged.
- With no key, connecting a number fails with an error naming `HATCH_ENCRYPTION_KEY`. There's no default, for the same reason as the Meta secrets.
- Why: the secrets rule says tokens are encrypted at rest and only the service that uses them holds them. A database dump or backup alone then gives nothing away.
- Cost: losing the key means every number has to be reconnected. Back up `.env` before rebuilding the server.
- Considered: Postgres `pgcrypto` (the key would travel with every query); a key per workspace (more keys to manage, no real gain at this size); Vault or a cloud KMS (a new service, too much for now).

## 2026-12-03: A WhatsApp number belongs to exactly one workspace

- `phone_number_id` is unique across all of Hatch. Connecting it again in the same workspace (with a new token, say) updates the account. Connecting it from another workspace answers 409 "already connected to another Hatch workspace".
- Why: Meta sends a number's messages to one webhook, and the connector must know which single workspace they belong to.
- The check is the database's unique key, not a cross-workspace lookup. The tenant filter hides other workspaces' rows, so the insert failing is how we find out, and it holds even when two requests race.

## 2026-12-05: A Meta simulator stands in for Meta when testing, on its own server

- `meta-simulator` is a small Spring Boot app that answers the Graph API calls the connector makes and sends signed webhooks when a pretend customer types on a pretend phone in its page. It isn't part of Hatch: no Hatch code knows about it, only config (`META_GRAPH_URL`).
- It runs on its own server with its own HTTPS address, so Hatch reaches it over the internet the same way it reaches Meta, and its webhooks take the same road as Meta's.
- It grows with Hatch: each feature that calls a new Meta endpoint adds it to the simulator.
- Why: Meta's test number only reaches five registered phones, every check needs a phone in hand, a second business number takes more Meta setup, and duplicates, retries or old messages can't be produced on purpose. Demos shouldn't depend on whose phone is in the room.
- Considered: Meta's test number only; WireMock-style stubs (no page to play the customer, no webhooks out); a Node script (outside our stack and tests); a simulator per account inside the connector (test plumbing in production code).
- Known limit: it only proves Hatch works with what we think Meta does. Each feature still gets one check against real Meta.

## 2026-12-05: The simulator is its own Meta app, with its own app secret

- The simulator signs webhooks with `SIMULATOR_APP_SECRET`, generated on its server. While staging uses the simulator, staging's `META_APP_SECRET` holds that value and `META_GRAPH_URL` points at the simulator. Switching back to Meta is those two lines in `~/hatch/.env` and a redeploy.
- Why: Meta's real app secret never leaves staging. A copy on another server would be one more place it could leak from, for no gain.
- Cost: while staging uses the simulator, Meta's real webhooks fail the signature check. It's one or the other.
- The simulator's page and API need a password (`SIMULATOR_PASSWORD`, HTTP Basic). Its Graph API paths don't: they check the bearer token, like Meta.

## 2026-12-05: Work outside a web request gets its workspace from `WorkspaceScope`; the only cross-workspace read is a named native query

- Event listeners have no `X-Workspace-Id`. They run their work in `WorkspaceScope.run(event.workspaceId(), work)`, a Java 25 `ScopedValue` that the `@TenantId` resolver checks before the request header. The transaction opens inside the scope, so Hibernate's tenant filter applies exactly as it does for a web request.
- Webhooks can't know the workspace until they've looked it up. That lookup (which workspace owns this `phone_number_id`) is the one read that crosses workspaces: `findWorkspaceIdAcrossWorkspaces`, a native query, because Hibernate's tenant filter doesn't apply to native SQL. The name says what it does, and only `NumberOwners` calls it.
- Why: the workspace rule says scoping happens through `@TenantId`, never by hand. A `ScopedValue` can't leak into the next message the way a forgotten `ThreadLocal` could, and the scope is visible in the code.
- Considered: passing `workspaceId` to every repository method (scoping by hand, easy to forget once); turning the tenant filter off for listeners (one missed `WHERE` and a customer sees another's chats).

## 2026-12-05: Contacts live in inbox-service, keyed by WhatsApp ID per workspace

- inbox-service owns `contacts`. A contact is unique per workspace on `wa_id` (the customer's number, digits only). The same person messaging two workspaces is two contacts, so no data is shared between customers.
- Why: the inbox is the first and main place contacts show up, and it's where their conversations live. Keying by `wa_id` matches what every webhook carries.
- Open: Meta has started adding `user_id` (business-scoped IDs, for WhatsApp usernames) next to `wa_id`. We'll revisit the key if messages start arriving without a `wa_id`. If flows need custom fields on contacts, flow-engine publishes `contact.updated`.

## 2026-12-06: Messages are ordered by Meta's time, with ties broken by when Hatch stored them

- A chat orders its messages by `sent_at` (Meta's timestamp), then `stored_at` (when inbox-service stored the message, to the microsecond). The inbox list orders conversations by their newest message, the same way.
- Why: Meta's timestamps are whole seconds, so two quick messages share a `sent_at` (seen on staging in 004 slice 3). Arrival order is the best tiebreaker we have. `sent_at` still comes first, so a message Meta delivers late still lands where it was sent.
- Considered: arrival time alone (wrong when Meta delivers out of order); the row's UUID (random, so the order would be too); a database sequence (works, but `stored_at` also says when a message reached us, which helps when debugging delays).

## 2026-12-06: A reply is sent once: the browser picks its ID, and each step dedupes on it

- The browser gives each reply a UUID (`crypto.randomUUID()`) before posting it. inbox-service stores the reply under that ID, and a request with an ID it already has returns the stored reply instead of sending again. The connector records each message ID it sent (`sent_messages`) and skips a `message.send` it has seen.
- Why: double clicks, retried requests and RabbitMQ redeliveries all happen, and a customer must never get the same reply twice.
- Known limit: WhatsApp's API has no idempotency key. If the connector's commit fails after Meta accepted a message, the retry sends it again. That needs a database failure in a window of milliseconds, so we accept it.
- Considered: a server-made ID (a retried POST can't tell it's a retry); an outbox table for `message.send` (more machinery than one publish inside the request's transaction warrants at this size).

## 2026-12-06: Meta's refusals end a reply as failed; only our own failures are retried by the listener

- A 4xx from Meta becomes `message.status` FAILED with Meta's own reason, straight away. No answer or a 5xx is retried in the connector, 3 tries a second and then two seconds apart (Spring Framework 7's own `RetryTemplate`, no new dependency), then FAILED with "WhatsApp couldn't be reached…". Listener retry and the dead-letter queue are only for our own failures: database, RabbitMQ, a number not connected in the workspace.
- Statuses only move forward (sending, sent, delivered, read). FAILED is final, and is ignored once a reply was delivered or read.
- Why: a refused message would only be refused again, and an agent needs to see why at once. A failed reply stays failed; sending it again is a new message, which the agent decides.
- Considered: listener retry for everything (4xx retried for nothing, and the bubble stuck on "sending" when it gave up).

## 2026-12-06: Status webhooks for a message Hatch didn't send are dropped with a 200

- The connector maps a status's `wamid` to our message through `sent_messages`. A `wamid` it doesn't know is logged and dropped, and Meta gets its 200.
- Why: such a status is almost always for a message sent from the same number outside Hatch. In theory it could be ours, overtaking the commit that stored its `wamid`, but Meta reports statuses seconds after a send and our commit follows Meta's answer within milliseconds. Losing that race costs one tick.
- Considered: answering 500 so Meta retries (Meta would retry for days for every message sent outside Hatch); holding unknown statuses for a while (a table and a sweeper for one tick).

## 2026-12-07: The connector keeps its own 24-hour window per customer

- `customer_windows` records when each customer last wrote to each number, moved forward with every incoming message. A free-form message outside the window ends as `message.status` FAILED with a clear reason and never reaches Meta. The inbox checks the same rule first, so agents see it before sending.
- Why: the connector is the one place every message goes through. Bots (milestone 4) will send through `message.send` without the inbox, so the inbox's check alone wouldn't cover them. Meta would refuse too, but later and with an error code.
- It goes through `@TenantId` like everything else, not a native upsert that would set `workspace_id` by hand.
- Renamed at 005's close to `reply_windows` (`ReplyWindows`, migrations V5 and V6), so the connector, the inbox and the UI all call it the reply window.

## 2026-12-07: The inbox socket pushes conversation IDs only, and accepts any origin

- `/ws/inbox` only ever sends `{"conversationId": "…"}`. The browser reloads that conversation over REST, where the token and the workspace membership are checked again. A socket that outlives its user's token or membership leaks nothing.
- inbox-service accepts the handshake from any origin. The gateway rewrites `Host`, so Spring's same-origin check would refuse every browser. What stops another site from opening a signed-in socket is the gateway's session cookie, `SameSite=Lax` (checked on staging), which browsers don't send on a cross-site WebSocket. The gateway also checks the user belongs to the workspace in `?workspace=`.
- Considered: STOMP topics (a protocol and a frontend library for one kind of hint); server-sent events (the gateway, Caddy and the dev proxy were already set up for WebSocket); pushing whole messages (two ways to get the same data, and content reaching a socket that has lost access); an allowed-origin setting per environment (one more value to keep in step with Caddy, for no gain while the cookie does the job).

## 2026-12-10: The Meta simulator moves to the staging server, as its own compose project

- The simulator now runs on the staging server at `https://sim.62-83-135-66.sslip.io`. This replaces "on its own server" in the 2026-12-05 entry.
- It's a compose project of its own (`meta-simulator`, code in `~/meta-simulator/app`), so Hatch deploys never restart it and its in-memory subscriptions and chats survive them.
- Staging's Caddy serves it over a `hatch-simulator` network. Only Caddy joins that network from Hatch's side, so the simulator can't reach Hatch's database or RabbitMQ.
- Hatch still reaches it the way it reaches Meta: the connector calls its public HTTPS address, and its webhooks come in through staging's public `/webhooks/meta`.
- Why: on the shared server, another user's nginx took ports 80 and 443 in the seconds between our Caddy stopping and starting (007, Problems faced). We don't control that server and must not touch other users' services. We do control staging.
- Considered:
  - Another port on the shared server. Its firewall would need opening, and Caddy can't renew its certificate without 80 or 443.
  - Asking the nginx owner to proxy our address. That depends on someone else, and their next change could break it again.
- Cost: the simulator shares staging's memory (about 400 MB of the 8 GB). Its traffic to and from Hatch leaves and re-enters the same machine, so it no longer proves the connection between two different servers. Real Meta still does that, in each feature's one real check.

## 2026-12-10: The flow builder's canvas is hand-rolled

- `flows/flow-canvas` uses plain pointer events: steps are absolutely positioned cards, lines are SVG curves, and pan and zoom are one CSS transform. The flow logic is pure functions in `flow-graph.ts`, so it's tested without a browser.
- Why: the builder is the main screen, and how dragging feels matters most there. What we need (move, connect, pan, zoom, fit) is a few hundred lines. It also keeps the no-UI-library line from 2026-12-01, with nothing to break on the next Angular upgrade.
- Considered: `@foblex/flow` (Angular-native, no extra dependencies, but a big API whose look comes through its own components); `ngx-vflow` (signals-based, but pulls in three d3 packages).
- Cost: we own the gesture edge cases (touchpads, pointer capture, zoom maths). A minimap and snapping would be ours to build if we want them.

## 2026-12-10: The flow definition's records live in shared-events

- `com.hatch.events.flow` holds `FlowDefinition` and a sealed `FlowNode` with a record per kind of step, mapped by Jackson on `type`. shared-events gets its first dependency, `jackson-annotations`, for that.
- Why: the definition is the payload of `flow.published`. platform-service checks it before publishing and flow-engine runs it, so both need exactly the same shape. The builder's TypeScript mirrors it in `flow.models.ts`.
- A new kind of step is a new record. flow-engine switches over the sealed type, so it won't compile until it can run the new step.
- Considered: the definition as a JSON string in the event, with a model in each service (two copies of every kind of step, drifting apart).

## 2026-12-10: message.send says who wrote the message

- `MessageSend` gets a `sender`, `AGENT` or `BOT`. inbox-service stores the bots' messages from `message.send`, and skips any message that isn't `BOT`.
- Why: an agent's reply is published just before its transaction commits, and the inbox now listens to `message.send` too. Guessing "an ID I don't have yet is a bot's" would race with that commit. The inbox's own listener could file the agent's reply as the bot's, and the reply's commit would then fail on the duplicate ID.
- Considered: flushing the reply before publishing, and letting the database's duplicate key plus a retry sort it out (it works, but only through a failure and a stack trace on every reply); a separate routing key for bot messages (it changes the connector's binding).
- Cost: a field on a shared event, so every place that builds one changes (inbox, flow-engine, one connector test). Adding a field is allowed by the event rules.

## 2026-12-10: Flow steps run through a switch on the sealed node type, not a NodeExecutor interface

- `FlowRunner` picks what to do with a `switch` over the sealed `FlowNode`, and each step type has its own small class (`SendMessageStep`). There's no `NodeExecutor` interface, though flow-engine.md had planned one.
- Why: the compiler already makes the `switch` cover every step type, so a new one can't be forgotten. An interface plus a registry would add a lookup by type and a place to forget registering the new class, for no gain.
- Considered: the planned `NodeExecutor` with one implementation per step type.
- Cost: `FlowRunner` lists every step type, so the `switch` grows by one line per step type. If it ever needs per-step dependencies it can't easily pass, revisit.

## 2026-12-10: The bot's messages reach the inbox through message.send, not message.sent

- inbox-service listens to `message.send` and stores the bot's messages as soon as the engine asks to send them. `message.sent` and `message.status` then move their ticks, as they do for replies.
- Why: a message refused before it reaches Meta (a closed window, a bad number) never gets `message.sent`, so through that event a failed bot message would be invisible in the chat. Taking `message.send` also left `MessageSent` and the connector alone.
- Considered: adding what was sent and to whom to `message.sent`, as inbox-service.md and shared-events.md had planned.
- Cost: the bot's answer and the customer's message travel on separate queues, so the answer can arrive first. It fails, and the listener's retry stores it a second later; a longer gap dead-letters it.

## 2026-12-10: Code says node and edge; people see step and line

- In code, a flow is made of nodes and edges, everywhere: identifiers, types, the JSON definition and the database. That matches `FlowNode` and `FlowEdge` in shared-events. What the user reads (labels, hints, error messages) says step and line.
- Why: 009's close-out review found one concept under four names (`moveStep(NodeMove)`, `problemsByStep` keyed by `nodeId`, an error about "connections"). The model and the stored JSON already say node and edge, and renaming those would touch the event and the stored data. The builder's words are friendlier for a business owner.
- Considered: step and line in code too (closer to the product's words, but the shared model and stored definitions would disagree with it).
- Cost: the builder's identifiers get renamed in 010's first slice, alongside the other structural fixes from 009's review.

## 2026-12-10: A bot's variables belong to its run, not to the contact

- In 010 a variable (an Ask question's answer, a Set variable or Parse value) lives in `flow_runs.variables` and ends with the run. `{{vars.name}}` reads it.
- Why: every 010 example (a name, a number of guests, a yes/no) is used within the same conversation. Keeping answers on the contact would add a `contact.updated` event, a second place that holds customer data, and a question about how long we keep it.
- Considered: storing answers on the contact in inbox-service (the open question in inbox-service.md), so a later conversation could use them.
- Cost: a returning customer is asked again. Revisit when a flow needs to remember someone across conversations; inbox-service.md's open question stays open.

## 2026-12-10: Turning a bot off cancels its waiting runs; a new version doesn't

- When a bot is turned off, its runs that wait for a reply end `CANCELLED`, so the customer's next message gets no bot answer. Publishing a new version leaves waiting runs on the version they started on.
- Why: "Turn off" has to stop the bot at once (009's promise to businesses), including halfway through a conversation. A new version shouldn't cut a conversation short, and the waiting run's question belongs to its own version anyway.
- Considered: letting waiting runs finish on their version after a turn off (the bot would keep talking after being switched off); moving waiting runs onto the new version (the node they wait on may not exist there).
- Cost: a customer halfway through a conversation when the bot is turned off gets no answer to their reply. The inbox still shows it.

## 2026-12-10: A flow may loop only through an Ask question

- `FlowChecker` refuses any loop unless it passes through an Ask question, so the bot always waits for the customer before going round again ("Sorry, I didn't catch a number" → back to the question). The engine still stops a run after 50 steps per message.
- Why: a loop through a question is the natural way to ask again, and it shows the retry on the canvas. A loop that never waits would spin until the step cap and spam the customer.
- Considered: validation inside Ask question ("expect a number, else ask again"), which hides the loop inside a step; or no loops at all (009's rule), which makes asking again impossible.
- Cost: every retry is drawn by hand. 011's Delay will need its own answer, since it also waits.

## 2026-12-10: A waiting run takes the customer's next message, and a contact has one active run

- If a contact has a run waiting for an answer on a number, their next text message is that answer, even when it matches another bot's keyword. One `RUNNING` or `WAITING` run per workspace, number and contact, across all bots, held by a partial unique index. A run that waited more than 24 hours expires when the next message comes, and that message matches triggers as usual.
- Why: a customer answering "menu" to "What would you like?" means the answer, not Welcome Bot. One active run keeps two bots from talking over each other.
- Considered: keywords first (any answer that matches a keyword restarts a bot); a scheduler that expires runs at the 24-hour mark (nothing needs to happen at that moment, since a send would be refused anyway).
- Cost: no escape word yet, so a customer stuck in a question can't start another bot until they answer or a day passes. "STOP" stays an open question in flow-engine.md.

## 2026-12-10: Parse's rules: the first match wins, and "not" makes a yes/no unclear

- NUMBER: the first number; commas only as thousands in groups of three ("1,200" is 1200, "4,5" is 4); a point is a decimal. It's kept without commas, so a Condition can compare it. EMAIL: the first address. YES_NO: the first whole word from a short list (yes, y, yeah, yep, yup, sure, ok, okay / no, n, nope, nah); a "not" before it means not found, so "not sure" is neither.
- Why: small rules a business owner can read in the inspector and predict. English-style numbers match the businesses we demo with.
- Considered: "not" as a no-word (the plan; "not sure" would be a no), "1.200" as a thousand (European style; ambiguous with decimals), dates (formats and time zones vary too much).
- Cost: European thousands and other languages' yes/no aren't understood. The rules live in two places, `ParseStep` and `PARSE_KINDS` in the builder; change both together.

## 2026-12-10: The variables panel inserts into the open text box through a page-scoped service

- Clicking a value in the variables panel puts `{{vars.x}}` where the cursor was in the inspector's text box. `TextInsertion`, provided by `FlowBuilderPage`, holds the text box on screen; `MessageTextField` registers itself and lets go on destroy.
- Why: the panel sits in the palette column, far from the inspector in the component tree, and the insert has to reuse the field's own `setRangeText` so the focus and the next keystrokes aren't lost (009's bug).
- Considered: a panel that only lists the values (the `+` buttons in the field already insert); passing an output up through the page and back down to the inspector (more wiring through components that don't care).
- Cost: one small service with a register/release contract. With no text box on screen the panel's buttons are disabled.

## 2026-12-11: Hand over to a human and Delay move from 011 to their own feature (012)

- 011 ships Send template, Buttons, List and a template's "Wait for a tap". Hand over and Delay become 012.
- Why: both need plumbing of their own. Hand over needs a new event between flow-engine and inbox-service and a takeover state in the inbox. Delay needs a way to wake a run later. The other four steps share one shape (send, wait, branch on the answer) and ship together.
- Considered: one big 011 with all six steps, which would run to more than a few sittings.
- Cost: bots can't hand a chat to a person or pause until 012.

## 2026-12-11: A Send template step keeps a copy of its template; the engine never looks templates up

- When a template is picked, the builder stores its name, language, header and body text, and its quick replies, in the step. The engine fills in the values and sends the event. Whether the template is still approved is the connector's check at send time, as for the inbox (008). A refusal shows as a failed message in the chat. A value that comes out empty fails the run instead of sending something Meta refuses.
- Why: templates belong to the connector, and services don't read each other's data. Approval can change a minute after publishing anyway, so checking at publish would give false comfort.
- Considered: platform-service asking the connector at publish (REST for a check that can go stale); the connector filling in the text for the inbox (it would have to send it back).
- Cost: the copy can drift if a template is edited and approved again on Meta, and the inbox would show the old body. Picking the template again refreshes it.

## 2026-12-11: A tap matches its step by ID; typed text never matches a choice

- Buttons and List send each choice as `<step id>:<choice id>`. A tap leaves the waiting step by the choice whose full ID matches, and anything else (typed text, a tap on another step's message) leaves by `other`. A template's quick reply has no ID of its own, so its output is named by its text, which Meta sends back as the payload.
- Why: a tap on an old message from another bot can't take the wrong path, and a typo can't pick a choice. `other` plus a Condition covers "they typed Delivery" when a business wants it.
- Considered: matching typed text against titles (a typo picks the wrong path); one generic "Choices" step with a style switch (Buttons and List have different limits and look different in the builder).
- Cost: a tap on an older template with the same quick-reply text also matches, since the payload carries no step ID. Accepted.

## 2026-12-11: A field added to a flow step has a default in its record

- A new field on a step's record is an object type that the record's constructor defaults: `null` lists become empty, a missing `Boolean` becomes `false`. Drafts and published versions are stored as JSON and are never migrated.
- Why: Jackson 3 refuses a missing primitive field. Adding `boolean waitForTap` broke every bot saved before it (011, Bugs fixed). A data migration over JSONB drafts in two services is heavier and easy to get wrong.
- Considered: a Flyway migration rewriting stored definitions; turning off `FAIL_ON_NULL_FOR_PRIMITIVES` globally, which would hide real mistakes elsewhere.
- Cost: the frontend still sees the old shape of a stored draft, so `withDefaults` in `flow-graph.ts` fills the same fields in when the builder loads one.

## 2026-12-11: The engine keeps its own record of which chats the team has, fed by events

- The inbox owns the conversation and shows who has it. The engine keeps `paused_conversations` per number and contact and checks it on every message. A bot's Hand over pauses the chat in the engine's own transaction, then tells the inbox (`conversation.handed_over`). An agent taking over or handing back tells the engine (`conversation.taken_over`, `conversation.handed_back`). Each side keeps the time of the change it applied, and an older change counts for nothing, since the events travel on separate queues (012).
- Why: services don't read each other's data, and the engine gets `message.received` straight from the connector. The bot must be quiet from the very next message, before the inbox has heard anything.
- Considered: the engine asking the inbox over REST on every message (a call per message, and bots stop when the inbox is down); the inbox dropping messages before the engine (they don't pass through it); pausing only once the inbox confirms (the bot could answer in between).
- Cost: the state lives in two places. A forgotten handover keeps bots quiet for that customer until someone hands it back.

## 2026-12-12: Replying to a chat takes it over from the bots

- An agent's reply or template send in a chat the bots have makes it the team's and publishes `conversation.taken_over`, in the reply's own transaction. The engine pauses the chat and cancels the contact's waiting run. Handing back is manual (012).
- Why: a bot and a person must never talk over each other, and agents forget buttons.
- Considered: only the Take over button (two voices whenever someone forgets); releasing the chat on its own after a quiet spell (needs a timer in the inbox; still an open question).
- Cost: an agent who only wants to add a quick note stops the bot for that customer, until they hand it back.

## 2026-12-12: A Delay is a database poll in the engine, and a woken run gets a stand-in message

- `DelayStep` saves the run WAITING with `wake_at`. `DueRuns`, Spring's `@Scheduled` every 15 seconds, wakes due runs, each locked and checked again in its own transaction inside its workspace's scope. A woken run carries on with a `MessageReceived` built from the run, with its ID `wake:<run>:<step>:<wake time>` in place of a wamid, so no step had to change (012).
- Why: no new infrastructure or dependency, survives restarts, and a second engine instance can't wake a run twice.
- Considered: RabbitMQ delayed messages (a broker plugin, or a queue per delay length); a timer in memory (lost on restart); Quartz (a dependency for one query); a context record the steps take instead of `MessageReceived` (a refactor of every step, not needed).
- Cost: a delay can end up to 15 seconds late, and the query runs every 15 seconds whether or not anything is due.

## 2026-12-09: Templates live in the connector, kept as Meta sends them, and synced on request, on connect and by webhook

- whatsapp-connector owns `templates`. Each row keeps Meta's `components` array as JSONB, as Meta sent it; the list endpoint flattens it into header, body, footer and buttons for the page. Hatch syncs when someone presses Sync now and when a number is connected, and Meta's `message_template_status_update` webhooks change statuses in between (007). Logged at 007's close-out, 2026-12-12.
- Why: the connector is the only service that talks to Meta, and sending (008) needs Meta's exact structure back. Statuses are what change on their own, and the webhook covers them.
- Considered: a column or table per component kind (and 008 would still need Meta's shape); templates in platform-service; a sync on a schedule (calls to Meta for nothing most of the time); calling Meta from the webhook for a template not synced yet (a slow webhook makes Meta retry).
- Cost: a template made in WhatsApp Manager shows up only after the next sync, and the page parses JSON on every list.

## 2026-12-10: To send a template, the browser sends the text the chat shows; the connector builds what WhatsApp gets

- `POST /api/inbox/conversations/{id}/templates` carries the template's name, language, the values for its blanks, and `text`: the filled-in body, for the chat to show. inbox-service stores it and publishes `message.send` with a `template` field. The connector checks the template against its own synced copy (approved, as many values as blanks) and builds Meta's request from that copy and the values (008). Logged at 008's close-out, 2026-12-12.
- Why: inbox-service has no templates, and calling the connector to render a preview would put a REST call on the send path for a display string. The browser already fills the template in for its preview.
- Considered: inbox-service asking the connector to render or check first; a separate `template.send` event (`message.send` already carries dedupe, ticks and failures); a copy of the templates in inbox-service.
- Cost: a tampered `text` could make the workspace's own inbox show something other than what was sent. What the customer gets is always built by the connector.

## 2026-12-12: A Webhook step's call is made after the message's transaction, once, while the run sleeps on a deadline

- `WebhookStep` puts the run to sleep on the step with `wake_at` 15 seconds ahead and publishes a Spring event. After the transaction commits, `WebhookCalls` makes the call on a pool of 4 threads (and a queue of 100), then wakes the run by `worked` (2xx) or `didntWork` in a transaction of its own, only if the run still sleeps on that very call. If no answer comes, `DueRuns` wakes it by `didntWork` at the deadline, as it wakes a Delay (013).
- The call is never retried. This replaces "retry with backoff" from the engine's original plan.
- Why: the engine reads `message.received` with one consumer, so a call inline could hold every workspace's bots for up to 10 seconds, with a database connection held the whole time. A customer is waiting in the chat, so retries only make them wait longer; the `didntWork` way lets the bot builder decide what happens. The deadline also covers the engine restarting mid-call.
- Considered: calling inline in the step; a RabbitMQ queue of calls (more moving parts, and the answer still has to come back to the run); retries with backoff.
- Cost: a call that fails for a moment isn't tried again. A business that needs delivery guaranteed should answer 2xx at once and queue the work on its side. With `DueRuns` running every 15 s, a dead system can take up to 30 s to send the run by `failure`.

## 2026-12-12: The engine checks a webhook's address on every call; publishing checks only its shape

- platform-service's `FlowChecker` wants an absolute `https://` address with a host and no user info, at most 2000 characters. The engine's `WebhookAddresses` checks every IP the host resolves to before each call and refuses loopback, private, link-local (so the cloud metadata address), carrier-grade NAT, `0/8`, any-address, multicast and IPv6 unique-local ranges. The JDK `HttpClient` follows no redirects (013).
- Why: DNS can change after publish, so only a check at call time stops a bot being pointed at Hatch's own services (SSRF).
- Considered: checking at publish only; an allow-list of hosts per workspace (more setup for every business).
- Cost: DNS rebinding is still possible, because `HttpClient` looks the host up again to connect and can't be told to use the checked IP. Closing that needs another HTTP client, which is a dependency. The engine's tests call a plain http server on localhost, which only `hatch.engine.webhooks.allow-localhost-for-tests` allows.

## 2026-12-12: A Webhook answer over 64 KB counts as didn't work

- Decision: the engine reads at most 64 KB of a Webhook's answer, all within the 10 s answer timeout. A bigger answer goes on by didn't work and keeps nothing, rather than being cut off and read.
- Why: a JSON answer cut short wouldn't parse, so keeping it would save nothing while looking like it worked. A clear limit is easier to tell a business ("answer with less than 64 KB").
- Considered: reading the first 64 KB anyway; no limit (one slow or huge answer could tie up one of the 4 call threads and a lot of memory).

## 2026-12-12: Webhook calls are signed with a per-workspace secret that the workspace's members can see

- Decision: every Webhook call carries `X-Hatch-Signature-256: sha256=<hex HMAC-SHA256 of the body>`, keyed with a secret per workspace (`whsec_…`). flow-engine makes it on first use and stores it encrypted with its own `ENGINE_ENCRYPTION_KEY`. Settings shows it, with Copy and Rotate, to any signed-in member of the workspace.
- Why: the business's address is public, so it needs a way to tell Hatch's calls from anyone else's. It has to hold the secret to check signatures, so unlike WhatsApp tokens and database credentials, this one reaches the browser. That's the exception to "never sent to the frontend", and it's limited to the workspace's own members, through the gateway's membership check.
- Considered: custom headers with an API key the business types into the step (that secret would sit in plain text in the flow definition, two databases and the builder); one key for the engine and the connector (a leak of one would expose the other's secrets).
- Cost: any member can rotate it, which breaks the business's check until they paste the new one. There are no roles yet; when there are, Rotate should be an owner's.

## 2026-12-12: A Webhook step's ways out are named worked and didntWork

- Decision: the ports are `worked` and `didntWork` (`WebhookNode.WORKED`, `DIDNT_WORK`), the words the builder shows, rather than `success` and `failure`. Renamed at 013's close, after the principles review.
- Why: "same words everywhere". Parse already names its ports the way the builder says them (`found`, `notFound`). Stored versions are never migrated, so the rename had to happen before any real bot used the step.
- Cost: staging's test bot (Preorder Bot) was published with the old names and had to be republished.

## 2026-12-12: No Database step

- Decision: Hatch won't read or write a business's own database from a flow. The Database step (milestone 5's second half) is dropped, and milestone 5 closes with the Webhook step (013).
- Why: the Webhook step already lets a bot send data to the business's systems and use the answer. A business that wants its database in a flow puts a small API in front of it, which is how most would want it anyway. A Database step would mean storing database passwords, connecting from Hatch's server into customers' networks, a JDBC driver per database type and guarding every query against injection: the riskiest feature left, for little a webhook can't do. The time goes to milestone 6 instead.
- Cost: one fewer integration to show. CLAUDE.md's feature list, flow-engine's job and the Secrets rule no longer mention customer databases.

## 2026-12-12: A sharper, enterprise-grade look

- Decision: Hatch looks like a business tool first. Corners are small (8px panels, 6px controls and pills; only avatars stay round), borders 1px, shadows light, hover lifts and bouncy entrances gone, and Inter replaces Bricolage Grotesque and Figtree. Flow steps are grouped by what they do (messages, questions, logic, integrations, timing and team), with one colour per group in the palette and on the canvas.
- Why: asked for, to be less round and more enterprise. The rounded social-app look read as playful for something a business runs its customer chats on. Grouping makes a busy canvas easier to read.
- Cost: CLAUDE.md's design section changed. The brand (yolk, the bird, "Hatch a new bot") and the light gamification stay.

## 2026-12-12: The activity feed stores what happened, not sentences

- Decision: an `activity_items` row holds a kind, when, who did it (Keycloak ID), which bot, a few details as JSON and a `dedupe_key` that's unique per workspace. The frontend writes the sentence from the kind (`activity-display.ts`). People's and bots' names are joined in when the feed is read.
- Why: a renamed bot or person shows their current name, the wording can change without migrating rows, and the unique key makes a repeated event or a milestone reached twice harmless.
- Considered: storing the rendered sentence (simplest to show, but frozen names and wording), and building the feed from other tables on every read (no extra table, but messages and runs live in other services' databases).
- Cost: every new kind needs a sentence in the frontend before it shows well.
- Kept at the close: `FLOW_TURNED_OFF`, although the endpoint and event say unpublish. "Turn off" is the word the builder and the feed show, and the kind is stored in rows already on staging.

## 2026-12-12: Messages and finished chats are counted, never listed, and counting starts at the deploy

- Decision: platform-service listens to `message.received` and the new `flow.run.completed` only to count them: per workspace per UTC day (`activity_counts`) and per bot (`flow_run_counts`). The feed gets an item only for the first message and at milestones (10, 50, 100, 500, then every 1000). Each event is counted once, through `processed_events` in the same transaction. Older messages and runs aren't backfilled.
- Why: an item per message would drown the feed and copy the inbox's data into another service. Counts are enough for milestones and the dashboard's numbers. A backfill would mean reading other services' databases or replaying history, for numbers only a demo workspace has.
- Cost: on staging, the first message after the deploy showed as the workspace's "first customer message", and the week's numbers only start from 2026-12-12.

## 2026-12-12: "This week" on the dashboard is the last 7 days

- Decision: the quick numbers sum today and the 6 days before it, in UTC (`GET /api/activity/numbers` returns `since`).
- Why: a calendar week starts empty every Monday, which reads as "nothing's happening" on the day people check most.
- Cost: UTC days, not the workspace's own time zone; workspaces have no time zone yet.

## 2026-12-12: No XP and no levels

- Decision: Hatch has no points (XP) and no levels. Gamification is badges, streaks, the getting-started checklist and celebrations. 015's slice 1 (an XP ledger, egg → chick → fledgling → bird stages and a level card on the dashboard) was built, shown on staging and then removed at Ahmad's request.
- Why: Ahmad's call after seeing it. The levels were worked out from XP, so they went with it.
- How: `V8__xp_awards.sql` stays, since it had run on staging, and `V9__drop_xp_awards.sql` drops the table. CLAUDE.md's design section no longer mentions XP or levels.
- Cost: the egg → bird idea is gone for now. The mascot's poses stay for empty states and celebrations.

## 2026-12-12: Hatch's sign-in pages are a CSS-only Keycloak theme

- Decision: sign-in stays on Keycloak's own pages, with a `hatch` login theme on top of `keycloak.v2`: our CSS (tokens copied from the app), the bird, and our wording. Chosen per realm (`loginTheme`), not as the server-wide default.
- Why: Keycloak keeps handling passwords, registration and brute-force protection, and the user sees Hatch, not Keycloak. CSS and messages only, no copied FreeMarker templates, so Keycloak upgrades don't break it. The server-wide default would also apply to the account and admin consoles, which have no `hatch` version and fail.
- Considered: a sign-in form in the Angular app (would mean handling passwords ourselves, against 002's design), and copying Keycloak's templates (full control, but they break on upgrades).
- Cost: the colours live in two places (`styles.scss` and `hatch.css`). An existing realm needs the theme picked once in the admin console.

## 2026-12-12: The sign-in pages follow the theme picked in Hatch, through a cookie

- Decision: when someone picks light or dark in Hatch, the app also writes a `hatch-theme` cookie for its host and the hosts under it. A small script in the Keycloak theme reads it before the page draws. With no pick, both the app and sign-in follow the device.
- Why: Keycloak's pages are on `auth.<host>`, so they can't read the app's `localStorage`. A cookie is the one thing both can see, and it needs no server code.
- Considered: passing the theme in the login URL (it's lost on Keycloak's next page, such as register or a wrong password).
- Cost: it relies on sign-in being on a subdomain of the app, as on staging and with `localhost` locally. The cookie travels with every request to the gateway, which ignores it.

## 2026-12-12: Badges for the past come from what platform-service can prove, in a migration

- Decision: when badges arrived (015 slice 2), `V10` gave each workspace the badges its own data proves: first bot live, first message, number connected (also proven by a first message), first bot chat and 100 messages. Replies and templates from the inbox start from the deploy.
- Why: without it, a workspace that had done most of the checklist would see it unticked. A migration runs once, before any listener, so it can't race a badge being earned, and the badges keep their real dates. Backfilled badges add no feed items, since they're history.
- Considered: filling them in on the first read of `/api/progress` (two tabs at once would collide on the unique key), and asking inbox-service for its history (a cross-service call for a one-off).

## 2026-12-12: Gamification stops at badges and the checklist

- Decision: 015 closes after slice 2. Streaks and showing a new badge in the go-live celebration are dropped.
- Why: Ahmad's call once badges were live ("enough gamification"). With the enterprise-first design (2026-12-12), badges and the checklist already give the light layer CLAUDE.md asks for; the rest of the milestone (analytics, polish) and wrapping up matter more.
- Considered: building streaks (slice 3), which needed a new `team_actions` column and a UTC-day rule that would feel off for businesses far from UTC.

## 2026-12-13: Team members join through a link the owner shares, not an email

- Decision: the owner creates an invite for an email address and gets a one-time link (`/join#<token>`) to send however they like. The link works for 7 days, once, and only for a signed-in user with that email. Inviting the same address again replaces the old link. The joiner becomes a `MEMBER`; only the owner manages the team (017).
- Why: Hatch has no email service, which is what kept invites out of 002. A link needs none and travels over whatever the business already uses. Keycloak doesn't verify emails on staging, so the link is the real secret; the email check stops a forwarded link working for someone else's account.
- Considered: sending the invite by email (a mail provider and SMTP, a new service; it can come later and send the same link); adding a known user by email with no link (they'd have to have signed in once, and they'd never be asked); Keycloak groups or organizations (tenancy stays out of Keycloak, 2026-12-01); an open "anyone with the link" workspace link.
- Cost: the owner has to pass the link on themselves.

## 2026-12-13: Invite tokens are stored hashed and travel after the #

- Decision: platform-service keeps only the SHA-256 of an invite's token (a one-way fingerprint: it can check a token it's shown, but a leaked row can't be turned back into a link). The link puts the token in the URL fragment, which browsers never send to a server, and the app posts it to `/api/invites/lookup` and `/api/invites/accept` in the body.
- Why: a token is a bearer secret (whoever holds it can use it), and "secrets are never logged": a path or query string would land in Caddy's and the gateway's logs.
- Cost: the link is shown once, when it's made. Afterwards the owner can only make a new one. The lookup is a POST, though it only reads.

## 2026-12-13: Mailpit catches Hatch's email, locally and on staging

- Decision: Keycloak sends its emails (verification first, 018) over SMTP to Mailpit, a mail catcher in our compose that keeps every email and shows it in a web page instead of delivering it. Locally at `localhost:8025`; on staging at `mail.<address>`, behind a password. The SMTP host, port and sender come from the environment.
- Why: Hatch has no mail provider, and staging's sslip.io address can't carry SPF or DKIM records (the DNS entries that tell inboxes a sender is genuine), so real mail from it would likely land in spam. Mailpit needs no outside account or secrets, and demos don't depend on whose inbox is in the room, like the Meta simulator.
- Considered: a real provider on staging (Brevo, Resend, Gmail with an app password); Mailpit as its own compose project like the simulator (it's Hatch's own mail server, so restarting with Hatch is fine).
- Cost: nothing reaches a real inbox from staging. Mailpit's page holds every email staging sends, so its password matters. Going live means a provider and new SMTP values, no code.

## 2026-12-13: Joining needs a confirmed email, and the page to come back to is kept in localStorage for a day

- Decision: accepting an invite needs the token's `email_verified` to be true (a missing claim counts as false), or 403 with `code: email-not-confirmed`, and the join page offers Sign out. The guard's return-to moved from `sessionStorage` to `localStorage`, kept for a day, and Hatch's landing page (`/`, `/dashboard`) never replaces it (018).
- Why: with Keycloak confirming addresses (018), the invite's email check (2026-12-13, team members) finally proves the joiner owns the address, but only if unconfirmed accounts are refused; sessions from before the switch keep refreshing their tokens without being asked. A new invitee confirms from a link that opens in a new tab, and that's the tab they look at next; `sessionStorage` is per tab, so the invite was lost there.
- Considered: trusting Keycloak alone to keep unconfirmed accounts out (true for new sign-ins, not for old sessions); passing the invite through Keycloak's redirect (the gateway always lands on `/`, 017); keeping `sessionStorage` and asking the invitee to go back to the first tab.
- Cost: the invite token can sit in `localStorage` for up to a day if the sign-up is abandoned, instead of until the tab closes. Any script on the app's origin could read either. Opening `/dashboard` signed out within that day goes to the saved invite rather than the dashboard.

## 2026-12-13: Staging moves to hatchbot.chat

- Decision: staging's address is `hatchbot.chat` (registered at Porkbun), with `auth.`, `mail.` and `sim.` under it, in place of `62-83-135-66.sslip.io`. Both DNS records are A records to `62.83.135.66`: the bare name and a wildcard. This replaces the address in the 2026-12-01 staging entry.
- Why: a name of our own, for demos and the report, and one that can carry SPF and DKIM records when real mail comes (2026-12-13, Mailpit). It also removes the risk of Let's Encrypt's rate limits on the shared sslip.io names (003). "hatchbot" keeps Meta's brand rule: no "WhatsApp", "Whats" or "Wa".
- Considered: the cheapest names that were free (hatchhq.xyz at about $2 for the first year, hatchhq.dev and hatchhq.app at about $9, a .com such as hatchflows.com at about $12). Keeping sslip.io.
- Cost: .chat renews at about $41 a year at Porkbun. Moving the address meant changing the defaults in five files, the server's `.env` files and the Keycloak client (`infra/keycloak/apply-site-address.sh`), and everyone was signed out once. Going back to real Meta needs the new webhook callback URL in the Meta app dashboard.

## 2026-12-13: Staging sends its email through Gmail

- Decision: on staging, Keycloak sends its emails (verify email, 018) through Gmail's SMTP server (`smtp.gmail.com:587`, STARTTLS), signed in as a new `myhatchbot@gmail.com` account with an app password, and sent from that address as "Hatch". Locally, Mailpit still catches everything. This replaces the staging half of "Mailpit catches Hatch's email, locally and on staging" (2026-12-13).
- Why: sign-ups on staging should get a real email, for demos and for testing with real people. A Gmail account needs no domain setup: Google signs the mail itself, so it passes SPF and DKIM without records on `hatchbot.chat`. The settings are all environment values (`SMTP_HOST`, `SMTP_PORT`, `SMTP_AUTH`, `SMTP_STARTTLS`, `SMTP_USER`, `SMTP_PASSWORD`, `MAIL_FROM`), so switching back or to another provider needs no code.
- Considered: a sending provider such as Brevo with a `hatchbot.chat` sender (another outside account, plus SPF and DKIM records at Porkbun; it also offered port 2525 while netcup blocked 587); Porkbun's hosted mailbox (about $36 a year); keeping Mailpit.
- Cost: the sender is a gmail.com address, not our domain. Gmail caps a free account at a few hundred emails a day, enough for staging. The app password lives in `~/hatch/.env` and in Keycloak's realm (masked when read back); only Ahmad sets it. netcup had to open outgoing port 587 first (018, Problems faced).

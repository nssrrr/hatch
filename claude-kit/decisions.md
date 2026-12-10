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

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

## 2026-12-01: On the staging server, root work is mine and `claude` only gets Docker

- I run everything that needs root myself, from scripts in `infra/server/` that I can read first. The `claude` user gets no sudo, only the `docker` group, which is what deploying needs.
- Why: I want to see and approve every root-level change on a server I pay for.
- Known limit: the `docker` group is root-equivalent, so this keeps root changes deliberate rather than impossible. The key stays out of git and should move out of OneDrive.
- Considered: passwordless sudo for `claude` (faster, but no review step).

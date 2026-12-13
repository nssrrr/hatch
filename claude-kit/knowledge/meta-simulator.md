# meta-simulator

> **Status:** slice 1 (006), replies and status webhooks (005), templates with a review panel and status webhooks (007), templates on the phone and quick-reply taps (008), buttons, lists and taps (011), and each business's own system for Webhook steps, with a set answer and signature checks (013) deployed at `https://sim.62-83-135-66.sslip.io`, on the staging server; slice 2 planned · **Base package:** `com.hatch.simulator` · **Port:** 8090 · **Database:** none
> Loaded automatically when working in `services/meta-simulator/`. Keep it short and true. Run `/sync-knowledge meta-simulator` if it drifts from the code.

## What it does

Pretends to be Meta, so Hatch can be tested and demoed without real WhatsApp numbers or phones. It answers the Graph API calls the connector makes, and when someone types as a pretend customer on the pretend phone in its page, it sends Hatch a signed webhook exactly like Meta's. The business's replies land on the pretend phone, and their progress (sent, delivered, read, or failed outside the 24-hour window) goes back to Hatch as status webhooks. It is **not part of Hatch**: no Hatch code knows it exists. It runs on the staging server as its own compose project, behind staging's Caddy at its own HTTPS address. Staging uses it when `~/hatch/.env` points `META_GRAPH_URL` at it and `META_APP_SECRET` holds its app secret.

## What it owns

- Its own app secret (`SIMULATOR_APP_SECRET`), which signs every webhook. Generated on its server by `infra/simulator/start.sh`.
- The page password (`SIMULATOR_PASSWORD`, user `hatch`). Also generated there.
- Two pretend businesses, fixed in `application.yml`: WABA ID, phone number ID, display number, a fake access token and seeded templates each (007).
- Each business's own system for Hatch's Webhook steps (013, `hooks/`), in memory: the last 20 calls (`HookCalls`), the answer it gives (`HookAnswers`: status, body, wait; 200 `{}` by default) and Hatch's webhook secret pasted for it (`HookSecrets`). `HookController` takes the call; `PretendSystems` checks its signature, keeps it and answers. The page gets each business's `hook_name` and `hook_path`.
- In memory: each business's templates (seeded, then changed on the page; `template/Templates`), which WABAs are subscribed, the pretend phone's chats (the customers' messages and the business's replies with their status), and the last 50 webhook deliveries.

## Talks to

**Listens to:** nothing. It isn't on RabbitMQ.

**Publishes:** nothing.

**REST endpoints:**

- Graph API, open (each call checks its bearer token), any `/v{n}.{n}` version:
  - `GET /{version}/{waba-id}/phone_numbers`
  - `POST /{version}/{waba-id}/subscribed_apps`
  - `GET /{version}/{waba-id}/message_templates` (007): the business's templates in Meta's shape, with Meta's cursor paging (`limit` 25 by default, `next` only when another page follows).
  - (not Meta) `POST /hooks/{hook-name}` (013): a business's own system, open like a real one would be. `hook-name` is the business's name in kebab case (`sunny-side-bakery`). 404 for an unknown name, 413 over 64 KB; otherwise it keeps the call, checks its `X-Hatch-Signature-256`, waits the set wait, and answers the set status and body.
  - `POST /{version}/{phone-number-id}/messages` (005): text up to 4096 characters, `template` (008) and `interactive` (011). Answers Meta's `messaging_product`, `contacts` and `messages[].id` (the wamid). A missing or wrong parameter gets Meta's `(#100)` error.
- The page at `/` and its API, behind HTTP Basic: `GET /sim/api/state`, `POST /sim/api/messages` (a customer writes), `POST /sim/api/chats/read` (the open chat's delivered replies become read; 005), `POST /sim/api/templates/{id}/review` and `POST /sim/api/templates` (approve, reject with a reason, pause, submit a new one; 007), `POST /sim/api/quick-replies` (tap a template's quick reply; 008), `PUT /sim/api/hooks/{hook-name}/answer` (`{ status 200–599, body up to 64 KB, delay_seconds 0–30 }`) and `PUT /sim/api/hooks/{hook-name}/secret` (`{ secret }`, blank forgets it; 013).

**Calls out to:** Hatch's webhook (`SIMULATOR_WEBHOOK_URL`, staging's `/webhooks/meta` by default): `messages` webhooks for what customers write and tap, `statuses` webhooks for the business's replies, and `message_template_status_update` webhooks for a review on the page (007).

## Key rules

- **Look exactly like Meta from the outside.** Same paths, same JSON (snake_case), same error shapes and codes. If Hatch has to special-case the simulator, the simulator is wrong.
- **Sign the exact bytes sent.** Serialise once, sign that `byte[]`, send that `byte[]`.
- **Only subscribed WABAs get webhooks**, as with Meta, status webhooks included. Unlike Meta, the delivery log says when that's why nothing was sent. Every attempt is logged, including Hatch's 4xx/5xx answers and an unreachable Hatch.
- **A reply's status only moves forward, one step at a time, and each step is sent once:** accepted, then `sent` about a second later, then `delivered` a second after that. `read` comes when the page has that customer's chat on screen and the browser tab is visible, and only for delivered replies.
- **The 24-hour rule, like Meta:** a reply to a customer whose last message is more than 24 hours old is still accepted, then fails with a `failed` status webhook carrying Meta's error 131047, word for word. It's the only failure the simulator makes.
- **No default app secret or password.** Without a password it won't start; without an app secret, sending fails with an error naming `SIMULATOR_APP_SECRET`.
- **Buttons and lists, like Meta (011):** `POST /{phone-number-id}/messages` takes `type: interactive` with `button` (1–3 reply buttons, titles up to 20) or `list` (button label up to 20, 1–10 rows across sections, titles up to 24, descriptions up to 72), body up to 1024, IDs required; anything else is refused with Meta's wording. A tap on the phone goes to Hatch as `interactive` with `button_reply` or `list_reply` (ID and title), and a template's quick reply as `button` with its text as payload, each with `context` pointing at the message tapped.
- **Templates, like Meta (007, 008):** a review sends `message_template_status_update` (entry `id` the WABA, `message_template_id` a number, `reason` NONE unless rejected), only for a status the template doesn't have already. A submitted name must be lowercase letters, digits and underscores. Sending a template checks it as Meta does (132001 missing or not approved, 132015 paused, 132016 disabled, 132000 wrong parameter count) and delivers it whatever the window; the phone shows it filled in, with its quick replies. A tap goes to Hatch as Meta's `button` message (`text`, `payload` = text) with `context` naming the template.
- **Grows with Hatch.** A feature that calls a new Meta endpoint adds it here, shaped like Meta's documented sample.

## Gotchas

- **It lives on the staging server, but apart from Hatch:**
  - It's its own compose project, with its code in `~/meta-simulator/app` and its secrets in `~/meta-simulator/.env`.
  - It publishes no ports. Staging's Caddy reaches it over the `hatch-simulator` network, which staging's compose creates, so deploy Hatch before starting it the first time.
  - Hatch deploys don't touch it. A Meta endpoint added for a feature needs its own simulator deploy (`infra/simulator/README.md`).
- **It moved here on 2026-12-10** from a shared server (`92.204.167.137`), after another user's nginx took that server's ports 80 and 443 (decisions.md, 2026-12-10). Nothing of ours runs there now.
- JSON is snake_case globally (`spring.jackson.property-naming-strategy`), because everything it speaks is Meta's format. The page's API is snake_case too.
- The webhook's `metadata.display_phone_number` is digits only; the Graph API's `display_phone_number` is formatted (`+1 555-010-0001`). Meta does the same.
- No CSRF tokens: the page's API only accepts JSON, which a cross-site page can't send without a CORS preflight, and none are allowed. Keep `consumes = APPLICATION_JSON_VALUE` on every page `POST`.
- The page redraws the thread on every poll, so a list can't stay open behind its button as on a real phone: it shows "☰ <label>" with the rows under it (011).
- **A restart forgets everything in memory.** Templates go back to their seeds. Subscriptions go, so the delivery log says "not subscribed" until the number is connected again in Hatch's Settings (the README says so after every update). The chat history goes too, so every customer counts as never having written, and replies fail with 131047 until that customer writes again.
- **Hatch's webhook secret never comes back** from the page's API: the state only says `hook_secret_set`. Each call's signature is checked in constant time and shown as `MATCHES`, `DOESNT_MATCH`, `NO_SECRET` or `UNSIGNED`; a call that doesn't check out is still answered, since the page is for seeing what Hatch sends (013).
- Deploy with `start.sh` detached (`nohup`, as in the README): an SSH drop mid-build once killed a deploy halfway.

## Open questions

- Retries, duplicates, old messages and other message types: slice 2 of 006.

## Features

- [006-meta-simulator](../features/006-meta-simulator/technical.md): the simulator itself.
- [005-live-chat-and-replies](../features/005-live-chat-and-replies/technical.md): the send endpoint, replies on the pretend phone, status webhooks and the 24-hour error.
- [007-template-sync](../features/007-template-sync/technical.md): seeded templates and `message_templates` with paging (slice 1), the Templates panel and status webhooks (slice 2).
- [008-send-a-template](../features/008-send-a-template/technical.md): `type: template` with Meta's checks (slice 1), quick replies on the phone and their taps (slice 3).
- [011-send-template-and-choices](../features/011-send-template-and-choices/technical.md): interactive buttons and their taps (slice 2), lists with `MessageChoice` and `list_reply` (slice 3).
- [013-webhook-step](../features/013-webhook-step/technical.md): `/hooks/{hook-name}` and "Your systems" on the page (slice 1), the set answer and wait (slice 2), pasted secrets and the signature check (slice 3).

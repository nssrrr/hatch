# Progress Report 2: The Meta Simulator

**Project:** Hatch, a no-code chatbot automation platform for WhatsApp Business accounts
**Student:** [TODO: name and student ID]
**Supervisor:** [TODO]
**Date:** [TODO: submission date]. Covers work up to 7 December 2026.

> [TODO: check this against your department's progress report template and word limit.]

## 1. Summary

Hatch's job is to send and receive WhatsApp messages through Meta's WhatsApp Cloud API. Testing that against the real Meta is slow and limited: Meta's free test number only reaches five registered phones, every check needs a phone in hand, and the situations that cause real bugs (a duplicate delivery, a customer who wrote 25 hours ago) can't be produced on purpose.

So I built a **Meta simulator**: a small Spring Boot application that Hatch can't tell apart from Meta. It answers the same Graph API calls with the same JSON and the same errors, and when someone types on a pretend phone in its web page, it sends Hatch a webhook signed exactly the way Meta signs them. It runs on its own server with its own HTTPS address. No Hatch code knows it exists. Switching Hatch's staging server between Meta and the simulator is two configuration values.

Status on 7 December 2026:

- **Slice 1 is done (5 December):** two pretend businesses, the Graph API calls for connecting a number, signed message webhooks, and a password-protected page with a pretend phone. A message typed on the pretend phone reached Hatch's staging server end to end.
- **It grew with feature 005 (6 and 7 December):** Hatch can now send replies to the pretend phone, and the simulator sends back "sent", "delivered" and "read" status webhooks, and enforces WhatsApp's 24-hour rule. Every slice of 005 was checked on staging with the simulator, without a real phone.
- **Slice 2 is still to do:** state that survives restarts, and Meta's awkward behaviour on demand (duplicates, retries, old messages).

## 2. Background: how Hatch talks to Meta

A business on WhatsApp has a **WhatsApp Business Account** (WABA) with one or more **phone numbers**, each with its own phone number ID, and an **access token** that lets an app act for it. Hatch talks to Meta in two directions:

- **Hatch calls Meta's Graph API** over HTTPS, with the business's access token: to look up the number when the business connects it, to subscribe Hatch's Meta app to the business account, and to send messages.
- **Meta calls Hatch with webhooks:** an HTTPS POST to Hatch's `/webhooks/meta` for every incoming message and every delivery status (sent, delivered, read, failed). Each webhook carries an `X-Hub-Signature-256` header, an HMAC-SHA256 of the body made with the Meta app's secret, which proves the webhook came from Meta. Meta only sends a business account's webhooks to apps that have **subscribed** to that account.

WhatsApp also has the **24-hour rule**: a business can only send free-form messages within 24 hours of the customer's last message. Outside that window, Meta refuses the message (error 131047), and only approved templates can be sent.

## 3. The problem: testing against the real Meta

Feature 004 got a real message from my phone into Hatch through Meta's test number, without business verification. But getting there cost real time, and it showed the limits of testing against Meta:

- Meta's free test number only reaches **five phones registered in advance**.
- **Every check needs a phone in hand.** A demo depends on whose phone is in the room.
- Checking that one workspace never sees another's messages needs **a second business number**, which means more Meta setup.
- **Meta's awkward behaviour can't be produced on purpose:** the same message delivered twice, a webhook Meta retries, a message from a customer who last wrote yesterday. Those are exactly the cases where messaging products have bugs.
- Setting Meta up was error-prone in itself. Messages didn't arrive because the webhook was on Meta's test copy of the app, which has its own secret and never gets real messages, and later because the business account wasn't subscribed to the app.

## 4. Requirements

From the feature's product document:

- As a developer, I want to send a message as a made-up customer, so that I can test the inbox without my phone.
- As a developer, I want to connect a pretend business number in Hatch, so that I can test connecting without a verified business.
- As a developer, I want a second pretend business, so that I can check one workspace never sees another's chats.
- As a developer, I want Meta's awkward behaviour (duplicates, retries, old messages) on a button, so that I can prove Hatch handles it.
- As a presenter, I want a demo that works the same every time, whoever's phone is in the room.

How we'll know it works:

1. A message typed on the pretend phone shows up in Hatch within a few seconds, every time.
2. Connecting a pretend number in Hatch works, and wrong details give the same kind of error real Meta gives.
3. No feature from here to milestone 4 waits on a phone or on Meta to be tested.

Out of scope: pictures, voice notes and other media files, and letting customers use the simulator.

## 5. Design

### 5.1 Architecture

```mermaid
flowchart TB
    tester["Tester's browser<br/>simulator page with the pretend phone"]
    agent["Agent's browser<br/>Hatch inbox"]

    subgraph simserver["Simulator's server, rootless Podman"]
        sim["meta-simulator (Spring Boot)<br/>behind Caddy, HTTPS"]
    end

    subgraph staging["Hatch staging server"]
        caddy["Caddy"]
        gateway["gateway"]
        connector["whatsapp-connector"]
        rest["inbox-service and the rest of Hatch"]
        caddy --> gateway
        gateway --> connector
        gateway --> rest
    end

    tester -->|"password login"| sim
    agent --> caddy
    connector -->|"Graph API calls<br/>to META_GRAPH_URL"| sim
    sim -->|"signed webhooks<br/>to /webhooks/meta"| caddy
```

### 5.2 The main idea: look exactly like Meta, and stay outside Hatch

The simulator has one rule: **if Hatch has to special-case the simulator, the simulator is wrong.** It uses Meta's paths, Meta's JSON field names (snake_case), Meta's error codes and Meta's signing. Hatch reaches it over the internet exactly as it reaches Meta, and its webhooks take the same route into Hatch as Meta's: through Caddy and the gateway to the connector.

Like Keycloak, it stands in for something outside Hatch, so it is not one of Hatch's services. It lives in the same Maven build (`services/meta-simulator`, package `com.hatch.simulator`) so it reuses the parent POM and the Dockerfile, but nothing in Hatch refers to it. The only change in Hatch was making the Graph API address configurable:

```
META_GRAPH_URL=https://<simulator address>     # default: https://graph.facebook.com
META_APP_SECRET=<the simulator's app secret>   # otherwise: the real Meta app's secret
```

### 5.3 The Graph API side (what Hatch calls)

Any API version in the path is accepted (`/v27.0/...`, and so on).

| Call | What Hatch uses it for | What the simulator answers |
|---|---|---|
| `GET /{version}/{waba-id}/phone_numbers` | Checking the details when a business connects a number | The number with its display number, verified name and quality rating, plus `paging`, as Meta returns them |
| `POST /{version}/{waba-id}/subscribed_apps` | Subscribing Hatch's app, so the number's webhooks flow | `{"success": true}`, and the business is marked subscribed |
| `POST /{version}/{phone-number-id}/messages` (added in 005) | Sending a reply | Meta's message ID (a `wamid`), followed by status webhooks |

Errors are copied from Meta, so Hatch's error handling is tested against the real shapes:

| Situation | Answer |
|---|---|
| No access token | 400, code 104 |
| Unknown access token | 401, code 190 |
| A token for another business account, or an unknown account | 400, code 100, subcode 33: "Unsupported get request. Object with ID ... does not exist" |
| A send with a missing parameter | Meta's "(#100) The parameter ... is required." |
| A reply to a customer who hasn't written for 24 hours | A `failed` status webhook with error 131047 |

### 5.4 The webhook side (what Meta sends)

When a pretend customer sends a message, the simulator:

1. **Builds Meta's payload:** the business account ID, the number's metadata, the customer's profile name and WhatsApp ID, and the message with a fresh `wamid`, a Unix timestamp and the text.
2. **Serialises it once and signs those exact bytes** with HMAC-SHA256 and the simulator's app secret. Signing an object and then serialising it again could produce different bytes and a signature that doesn't match.
3. **Posts it to Hatch, only if the business is subscribed,** as Meta does. This reproduces the exact trap from feature 004.
4. **Records the attempt in a delivery log:** time, business, Hatch's HTTP status or the error, and the payload. Unlike Meta, it also says when nothing was sent because the business isn't subscribed.

```mermaid
sequenceDiagram
    participant T as Tester on the pretend phone
    participant S as meta-simulator
    participant H as Hatch's<br/>whatsapp-<br/>connector

    T->>S: send a message as a customer
    S->>S: build Meta's payload with a fresh wamid
    S->>S: serialise once, sign those exact bytes with HMAC-SHA256
    alt the business is subscribed
        S->>H: POST /webhooks/meta with X-Hub-Signature-256
        H->>H: verify the signature, store, pass on to the inbox
        H-->>S: 200
        S->>S: delivery log: 200
    else not subscribed
        S->>S: delivery log: not sent, the business isn't subscribed
    end
    S-->>T: the bubble shows whether Hatch got it
```

### 5.5 Pretend businesses

Two businesses are fixed in the configuration, with fictional numbers in the 555-01xx range. Fixed IDs matter because Hatch stores the phone number ID. Two businesses make the cross-workspace checks possible: connecting the same number from a second workspace must be refused.

| Business | Business account ID | Phone number ID | Display number |
|---|---|---|---|
| Sunny Side Bakery | 102030405060701 | 109876543210001 | +1 555-010-0001 |
| Nest Fitness | 102030405060702 | 109876543210002 | +1 555-010-0002 |

### 5.6 The page

The page is plain HTML, CSS and JavaScript served by the simulator, with no framework and no build step. It deliberately doesn't use WhatsApp's look or logo, and says it isn't Meta.

- **Left, "Meta":** the app's webhook URL and app secret (hidden behind "Show", with "Copy"), a card per business with the IDs and token Hatch asks for when connecting (each with "Copy") and a "Subscribed" pill, then the delivery log with each payload expandable.
- **Right, a pretend phone:** pick a business, type a name and number, and chat. Chips switch between customers who wrote before. Each bubble says whether Hatch got it ("✓ delivered to Hatch", "⚠ Hatch answered 401", "⚠ not delivered"). Since 005, the business's replies appear on the phone too.

The page polls the simulator's own JSON API every 2 seconds and only redraws the parts whose data changed, so open payloads and scroll positions stay put.

[TODO: add a screenshot of the simulator page next to the Hatch inbox showing the same conversation.]

### 5.7 Security

The simulator is on the public internet and can send signed webhooks to staging, so:

- **The page and its API need a password** (HTTP Basic through Spring Security, generated on the server). The simulator won't start without one.
- **The Graph API paths don't use that password.** They check the bearer token themselves, like Meta does.
- **No CSRF tokens are needed,** because the page's API only accepts JSON bodies. A page on another site can't send those without a CORS preflight, and the simulator allows none.
- **It has its own app secret,** generated on its own server. While staging uses the simulator, staging holds the simulator's secret, so Meta's real app secret never leaves staging.
- **No default secrets.** Without an app secret, sending fails with an error naming the missing setting.
- The pretend access tokens are in git, which is fine: they only open the pretend businesses, and sending a message needs the page's password.

The worst case if the page's password leaked is fake messages on staging.

### 5.8 Code structure

Packaged by feature, like Hatch's services:

| Package | Holds |
|---|---|
| `business/` | The pretend businesses, lookups by token and phone number ID, and which are subscribed |
| `graph/` | The Graph API endpoints and Meta-shaped errors |
| `webhook/` | The webhook payload, signing, sending and the delivery log (last 50 deliveries) |
| `phone/` | The pretend customers' chats, and validation of what the page sends (digits-only numbers, text up to Meta's 4096 characters) |
| `page/` | The page's JSON API |
| `security/` | Password login for the page, open Graph API paths |

The only dependencies are Spring's own web and security starters.

## 6. Growing with Hatch: replies, ticks and the 24-hour rule

The plan was for the simulator to grow with each feature that calls a new Meta endpoint. Feature 005 (replies from the inbox) was the first:

```mermaid
sequenceDiagram
    participant H as Hatch's<br/>whatsapp-<br/>connector
    participant S as meta-simulator
    participant P as Pretend phone page

    H->>S: POST /vN/PHONE-NUMBER-ID/<br/>messages (the reply)
    S-->>H: Meta's message ID (wamid)
    S->>P: the reply appears on the phone
    alt within the 24-hour window
        S->>H: status webhook: sent, about 1 s later
        S->>H: status webhook: delivered, 1 s later
        P->>S: the chat is on screen and the tab is visible
        S->>H: status webhook: read
    else the window has closed
        S->>H: status webhook: failed, error 131047
    end
```

It added three things:

- **Receiving replies:** `POST /{version}/{phone-number-id}/messages`, text only, with the reply shown on the pretend phone.
- **Status webhooks:** after accepting a reply, the simulator sends a signed `sent` status about a second later, then `delivered` a second after that. It sends `read` when the pretend phone has that customer's chat on screen and the browser tab is visible, and only for delivered messages.
- **The 24-hour rule:** a reply to a customer who hasn't written for 24 hours ends as a `failed` status with error 131047. This wasn't planned at first. It became the realistic way to make a reply fail on staging, and the 24-hour slice needed it anyway.

## 7. Deployment on a shared server

The simulator runs on its own server, a different one from Hatch's staging server, so that its webhooks reach Hatch over the internet like Meta's do. It is installed from `infra/simulator/`: a Compose file (the simulator plus Caddy, with only Caddy publishing ports), a Caddyfile and a `start.sh` script. The first time it runs, `start.sh` generates the page password and the app secret into a server-only `.env`, then builds and starts everything.

The server I was given access to is **shared with other users**, so the simulator only ever touches its own folder and its own Compose project. It also turned out to be quite different from the staging server: Oracle Linux with rootless **Podman** instead of Docker, and no sudo. Each difference broke the install in its own way:

| Difference from Docker | What broke | What I did |
|---|---|---|
| Short image names (`caddy:2-alpine`) are refused, because two registries are configured | The build | Base images are named in full (`docker.io/library/...`). Docker treats both forms as the same image, so staging was unaffected. |
| SELinux is enforcing | Caddy couldn't read its bind-mounted config | The mount is relabelled (`:z`) |
| After a reboot, Podman only restarts `restart: always` containers, and only if the user's services keep running after logout | The simulator wouldn't come back after a reboot | `restart: always`, and `start.sh` turns on lingering and the restart service, which needs no root |
| Port 80 is closed at the firewall, which I can't change | The usual HTTP certificate check | Caddy gets its Let's Encrypt certificate through port 443 alone (TLS-ALPN) |
| `podman-compose` doesn't recreate a running container whose image changed | A redeploy kept serving the old page | `start.sh` always uses `--force-recreate`, which Docker Compose accepts too |

`start.sh` uses Docker when it's there and `podman-compose` otherwise, so the same files work on both.

**Switching staging to the simulator** (5 December): the simulator's app secret was copied server to server into staging's `.env`, and `META_GRAPH_URL` was pointed at the simulator. Meta's real secret stays in that file as a commented-out line, and the previous file was kept as a backup. To go back to Meta, those two values are restored and staging is redeployed.

## 8. Decisions

| Decision | Why | Considered instead |
|---|---|---|
| **Build a Meta simulator, on its own server** | Meta's test number reaches five registered phones, every check needs a phone, a second business number needs more Meta setup, and duplicates, retries and old messages can't be produced on purpose. Demos shouldn't depend on whose phone is in the room. | Meta's test number only; WireMock-style stubs (no page to play the customer, no signed webhooks out, and a new dependency); a Node script (outside the project's stack, tests and Docker build); pointing each connected account at the simulator (test plumbing and a schema change in production code) |
| **The simulator is its own Meta app, with its own app secret** | Meta's real app secret never leaves staging. A copy on another server would be one more place it could leak from. Cost: while staging uses the simulator, Meta's real webhooks fail the signature check. It's one or the other. | Copying Meta's real secret to the simulator's server |
| **Password login through Spring Security** | Spring Security is already used by every Hatch service, and the Graph API paths need to stay open | Caddy's `basic_auth` (needs a password hash made by hand at install, and the Graph paths would need carving out anyway) |
| **Mimic Meta's 24-hour error (131047)**, added during 005 | The realistic way to show a failed reply on staging, and the 24-hour slice needed it | Leaving the rule only to Hatch's own checks |

The simulator has one known limit that no design removes: **it only proves Hatch works with what I think Meta does.** Payloads follow Meta's documented samples and the real webhook seen in feature 004, and each feature still gets one check against the real Meta before it's done.

## 9. Difficulties and how I resolved them

### 9.1 A shared server with Podman and no sudo

Covered in section 7. The server came without Docker or root access, and five differences between rootless Podman and Docker each broke the install. All five were solved without root, and without breaking the Docker-based staging server that shares the same Dockerfile.

### 9.2 A fresh Spring context in one test broke constructor injection

The "not subscribed" test asked Spring for a fresh application context, so no earlier test could have subscribed the gym. It failed with "ApplicationContext has been closed already". JUnit builds the test instance, injecting `MockMvc` from the cached context through the constructor, before Spring throws that context away. The test then used a `MockMvc` from a closed context. I dropped the fresh context instead: no test in that class subscribes the gym, a comment says to keep it that way, and the check looks the message up by phone number instead of assuming it comes first.

### 9.3 Typing during a send merged two messages (bug)

On the pretend phone, sending a message and typing the next one straight away sent "Hi! Do you have sourdAre you open late tonight?ough today?". The text box was only cleared once the simulator answered, so anything typed during the round trip landed in the old text. The box is now cleared as soon as the message is sent, like any chat app. If sending fails, the text goes back, unless something new is already being typed. The page has no automated tests, so this was checked by hand: two messages sent back to back give two separate bubbles, both delivered.

### 9.4 A redeploy kept the old container (bug)

After a fix was copied to the server and `start.sh` ran, the old page was still served. `podman-compose` rebuilt the image but, unlike Docker Compose, didn't recreate the running container. `start.sh` now always forces a recreate.

### 9.5 The SSH session dropped mid-build

During a redeploy, the SSH connection to the simulator's server dropped and took the Maven build with it. Nothing broke, because the old simulator kept running, but nothing was deployed either. The build now runs detached on the server (`nohup`), with its output in a log file, and the README says to do it that way every time.

### 9.6 Restarting the simulator unsubscribed the bakery

After an update, messages from the pretend phone showed "not delivered": the simulator keeps subscriptions in memory, so the restart forgot that Sunny Side Bakery was subscribed. Connecting the number again in Hatch's Settings subscribes it again, and the README says so after every update. Keeping state in a file is the first item of slice 2.

## 10. Testing and evaluation

### 10.1 Automated tests

The simulator's tests need no Docker (`./mvnw -pl meta-simulator verify`). Webhook tests run against a fake Hatch: a small HTTP server from the JDK that records what it receives.

| Test class | Count | What it proves |
|---|---|---|
| `GraphApiTests` | 7 in slice 1, +3 in 005 | The number is listed for its own token; any API version works; Meta's error codes 104, 190 and 100/33; Meta's wording for an unknown account; subscribing marks the business subscribed; the send endpoint |
| `CustomerMessageTests` | 7 | The webhook has Meta's shape field by field; the signature is the HMAC of the exact bytes received; every message gets its own `wamid`; nothing is sent for an unsubscribed business, and the log says why; Hatch's 401 is logged; empty text gets 400; a form post gets 415 |
| `PageLoginTests` | 5 | The page asks for a password, refuses a wrong one, shows the app secret only after login, and the simulator won't start without a password |
| `MisconfiguredSimulatorTests` | 2 | No app secret gives an error naming it and leaves the phone empty; an unreachable Hatch is logged as "Couldn't reach ..." |
| `StatusWebhookTests` (005) | 5 | A reply reports sent then delivered; status webhooks have Meta's shape; an open chat marks delivered replies read; nothing is read before it reached the phone; a reply to a customer silent for 24 hours fails with 131047 |

Totals: 21 tests at the end of slice 1, 24 after 005's first slice, 29 after its second. The connector's own tests still pass with the configurable Graph API address.

### 10.2 Checks by hand

- **Locally (5 December):** the simulator answered the connector's calls exactly like Meta, and in the browser a message to the subscribed bakery showed "✓ delivered to Hatch", while a message to the unsubscribed gym showed "⚠ not delivered" with the reason in the log. This check found the typing bug (9.3).
- **On its own server (5 December):** a valid Let's Encrypt certificate through port 443 alone; the Graph API answers like Meta over HTTPS, and a bad token gets 401 with code 190; the page asks for the password; both containers are set to come back after a reboot.
- **Staging switched to the simulator (5 December):** a webhook signed on the simulator's server reached staging and was verified (200). The same body with a forged signature got 401.
- **End to end on staging (5 December):** at 21:18:37 I connected Sunny Side Bakery in Hatch's Settings with the details from the simulator's page. The connector looked the number up and subscribed through the simulator. At 21:18:55 a message from the pretend phone reached staging and was verified.

### 10.3 Used to test feature 005 on staging

Every slice of feature 005 was checked on staging with the simulator instead of a phone:

- **Replies (6 December):** a reply sent from the Hatch inbox appeared on the pretend phone about two seconds later.
- **Ticks:** the simulator sent `sent` and `delivered` status webhooks one second apart, Hatch answered 200 to both, and the reply showed two ticks. Opening the chat on the pretend phone sent `read`, and the ticks turned to read. That check found a colour contrast bug in Hatch's read ticks.
- **Live updates (7 December):** a message from the pretend phone appeared in Hatch's open chat **908 ms** after clicking Send. A reply's ticks, timed from pressing Enter: sending 6 ms, sent 0.6 s, delivered 2.7 s, read 3.3 s (the simulator waits a second before each of its own steps).
- **Recovery:** with inbox-service stopped, a message sent from the pretend phone was accepted by the connector and held by RabbitMQ. When inbox-service started again, the message appeared in the browser about a second later, without a reload.

### 10.4 Against the success criteria

| Criterion | Evidence | Status |
|---|---|---|
| 1. A message typed on the pretend phone shows up in Hatch within a few seconds, every time | Every documented check delivered; 908 ms measured on staging with live updates | Met in every check so far. [TODO: no repeated timing measurement yet; add one if the report needs numbers] |
| 2. Connecting a pretend number works, and wrong details give Meta's kind of error | Connected on staging on 5 December. Meta's errors are covered by automated tests on both sides. The wrong-token and second-workspace cases weren't repeated by hand on staging. | Met |
| 3. No feature up to milestone 4 waits on a phone or on Meta | All four slices of feature 005 were checked on staging with the simulator | On track so far |

## 11. Limitations and risks

- **Drift from the real Meta.** The simulator proves Hatch works with what I think Meta does. Each feature still needs one check against the real Meta. [TODO: record whether feature 005 has had its check against the real Meta.]
- **State is in memory.** A restart loses subscriptions and the pretend phone's history. A customer who wrote before a restart then counts as never having written, which affects the 24-hour rule.
- **One or the other.** While staging uses the simulator, real Meta webhooks fail the signature check.
- **Not everything is covered yet:** text messages only, no templates, no webhook verification handshake (Meta's "Verify and save"), and no duplicates or retries on demand.
- **Some failures are hard to show even with the simulator.** Hatch's inbox refuses a reply outside the 24-hour window before it reaches the connector, so getting the simulator's 131047 on staging needs Hatch and the simulator to disagree about when the customer last wrote. Automated tests cover each step of that path instead.
- **The page's JavaScript has no automated tests.** Its one bug so far was found and checked by hand.

## 12. Next steps

1. **Slice 2:** keep state in a JSON file on a volume so it survives restarts; "deliver again" on any message (a duplicate with the same `wamid`); Meta-style retries when Hatch doesn't answer 200; messages dated in the past, for the 24-hour window; image, location and sticker messages in Meta's shapes.
2. **Milestone 3 (templates):** Meta's template listing, plus approving or rejecting templates from the simulator's page.
3. **The webhook verification handshake,** like Meta's "Verify and save".
4. **A deploy script** for the simulator's server, like staging's, if deploying by hand gets old.

A possible later idea: the same simulator could become a "try your bot before connecting a number" sandbox for Hatch's customers. It isn't part of this feature.

## Sources

Kit files this report was built from:

- `claude-kit/features/006-meta-simulator/technical.md` and `product.md`
- `claude-kit/knowledge/meta-simulator.md`
- `claude-kit/decisions.md` (2026-12-05 entries)
- `claude-kit/features/005-live-chat-and-replies/technical.md` (simulator changes, problems and staging checks)
- `claude-kit/features/004-connect-and-receive/technical.md` (problems with Meta's setup)
- `CLAUDE.md` (architecture and the simulator's place in it)

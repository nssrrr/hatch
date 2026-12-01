# inbox-service

> **Status:** running with its database and RabbitMQ, no features yet · **Base package:** `com.hatch.inbox` · **Port:** 8084 · **Database:** `inbox`
> Loaded automatically when working in `services/inbox-service/`. Keep it short and true. Run `/sync-knowledge inbox-service` if it drifts from the code.

## What it does

The live chat. It stores every contact, conversation and message from both directions (customer, bot, agent). It pushes updates to the browser in real time and lets a person reply or take over from the bot. It should feel like a messaging app, not a ticketing system.

## What it owns

- The `inbox` database and its Postgres user. No other service's user can connect to it.
- `contacts`: phone, name, profile details
- `conversations`: one per contact per WhatsApp number, with state (bot, human, closed) and the time of the last incoming message
- `messages`: direction, sender (customer, bot or agent), `wamid`, status, timestamps
- `processed_events`: event IDs we've already handled, for dedupe

## Talks to

**Listens to:** `message.received`, `message.sent`, `message.status`, `conversation.handover.requested`.

**Publishes:** `message.send` (agent replies), `conversation.takeover`, `conversation.released`.

**REST endpoints (planned):**

- `/api/inbox/conversations`: list, filter, unread counts
- `/api/inbox/conversations/{id}/messages`: history, plus sending a reply
- `/api/inbox/conversations/{id}/takeover` and `/release`
- `/api/inbox/contacts`

**WebSocket:** `/ws/inbox` (STOMP), one topic per workspace for new messages and status updates.

**Calls out to:** nothing external.

## Key rules

- Order messages by Meta's timestamp, not by arrival time.
- Bot messages show up in the inbox too, via `message.sent`.
- Outside the 24-hour window an agent can't send free text. The UI offers a template instead.
- Taking over pauses the bot for that conversation until the agent releases it.
- Show an agent's message straight away as "sending", then update it with the status ticks.
- Health waits at most 5 seconds for a database connection (`spring.datasource.hikari.connection-timeout: 5000`), so the status page reacts quickly when Postgres is down.

## Gotchas

None yet.

## Open questions

- Contacts live here for now. If flows need to save custom fields on a contact, the engine publishes `contact.updated`. Decide when we build the Set variable node.
- Should a takeover be released automatically after some time with no activity?

## Features

- [001-project-skeleton](../features/001-project-skeleton/technical.md): the service, its `inbox` database, RabbitMQ and health. No tables yet.

# 001 Project skeleton

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

Hatch doesn't exist yet. Before any customer-facing feature can be built, the product needs a foundation: the separate parts of the platform have to run, talk to each other, and show up in a web app. Without that, every later feature would also have to solve "how does this even run", and that slows everything down.

## Who it's for

Mainly me, as the builder, and anyone assessing the project. Customers never see the skeleton directly, but every screen they'll use sits on top of it.

## What it does

It gives Hatch a working home. The web app opens with its main navigation (Dashboard, Flows, Inbox, Templates, Settings). Each section has a friendly placeholder, and a status page shows that every part of the platform is up and healthy.

## User stories

- As the builder, I want to start the whole platform with a couple of commands so that I can get to work on any feature quickly.
- As the builder, I want a status page that shows which parts of the platform are healthy so that I can spot problems straight away.
- As an examiner or someone watching a demo, I want to see the app's structure and look early so that I understand where the product is going.

## How it works for the user

1. Open Hatch in the browser.
2. See the main app layout with the navigation and the Hatch mascot.
3. Click through the sections. Each one shows a placeholder saying what's coming.
4. Open the status page and see every part of the platform marked as healthy.

## Business value

- Every later feature ships faster because the foundation already works.
- The look and feel (social, slightly playful, dark mode) is set from day one, so later screens stay consistent.
- A working product from the first week keeps the project moving. Losing momentum is the biggest risk on this project.

## The fun part

- Empty sections show the bird mascot peeking out of its shell, with a line like "No bots hatched yet".
- The status page shows each part of the platform as an egg in one nest: a hatched chick when it's running, a gently rocking egg while it's being checked, and a cracked egg when it's not responding.

## How we'll know it works

- The whole platform starts from a fresh copy of the code with the documented commands.
- The status page shows every part as healthy.
- Starting the next feature needs no setup work.

## Out of scope

- Logging in and user accounts. That's the next feature (002).
- Anything to do with WhatsApp, flows or chats.
- Real dashboard content and gamification.
- Putting Hatch on the internet. That's its own feature (003).

## What was delivered

Everything above, plus:

- The look works on phones: the side navigation turns into a bottom tab bar, like a social app.
- Light and dark themes. Hatch follows the computer's setting until you pick one.
- The whole platform starts with a single command, or part of it if I'm working on one piece.
- The status page reacts within seconds when something stops, and recovers on its own when it comes back.

## Demo

About two minutes. Everything is running (`docker compose -f infra/docker-compose.yml --profile apps up -d`, then `npm start` in `frontend/`).

1. Open `localhost:4200`. Hatch opens on the Dashboard with its empty-state mascot. Point out the left navigation and the bird logo.
2. Click through Flows, Inbox, Templates and Settings. Each has its own placeholder saying what's coming.
3. Click the moon or sun button to switch theme. Mention that it follows the computer's setting until you choose.
4. Make the window narrow, or open it on a phone: the navigation becomes a bottom tab bar.
5. Open Status: "Everything's running." with five hatched chicks.
6. In a terminal, stop the database: `docker compose -f infra/docker-compose.yml stop postgres`. Within a few seconds four eggs crack and it says "4 of 5 parts aren't responding." The gateway stays up because it has no database.
7. Start it again (`... start postgres`). The chicks hatch again by themselves, with no restart.

# 001 Project skeleton

> **Status:** in progress · Technical side: [technical.md](technical.md)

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

- Empty sections use the bird mascot: "Nothing hatched here yet."
- The status page shows each part of the platform as a small card that lights up when it's healthy.

## How we'll know it works

- The whole platform starts from a fresh copy of the code with the documented commands.
- The status page shows every part as healthy.
- Starting the next feature needs no setup work.

## Out of scope

- Logging in and user accounts. That's the next feature (002).
- Anything to do with WhatsApp, flows or chats.
- Real dashboard content and gamification.
- Putting Hatch on the internet.

## Demo

Fill this in when the feature is done.

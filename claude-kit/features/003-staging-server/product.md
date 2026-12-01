# 003 Staging server

> **Status:** in progress · Technical side: [technical.md](technical.md)

## The problem

Hatch only runs on my laptop. Nobody else can try it, demos depend on my laptop being on, and WhatsApp can't deliver real customer messages to Hatch. Meta only sends messages to a public, secure web address, and a laptop doesn't have one.

## Who it's for

- Me, as the builder: I want to see every change running somewhere real.
- My supervisor and examiners, who should be able to open Hatch from anywhere.
- Meta's WhatsApp platform, which needs a secure address to send messages to.

## What it does

It gives Hatch a permanent, secure home on the internet: a copy of the whole platform that's always on, reachable over HTTPS, and updated with a single command whenever I want to show progress.

## User stories

- As the builder, I want to put the latest version online with one command so that I can show progress at any time.
- As my supervisor, I want to open Hatch in a browser from anywhere so that I can follow the project without needing my laptop.
- As the builder, I want a public, secure address so that WhatsApp can deliver real customer messages to Hatch while I'm building the inbox.
- As the builder, I want the server locked down from the start so that a test server doesn't become a security problem.

## How it works for the user

1. Open Hatch's address in any browser and see a valid padlock.
2. Use the same app as on my laptop, including the status page, which shows every part running.
3. After I deploy a change, refresh and it's there.

## Business value

- Real WhatsApp testing without tunnels or workarounds, which unblocks milestone 2 (live inbox).
- Demos and supervisor check-ins work any time, from any device.
- Deploying from day one removes the end-of-project rush and the "works on my machine" risk.

## The fun part

The status page doubles as a live health check for the online copy: five hatched chicks means everything's up.

## How we'll know it works

- Hatch opens over HTTPS with a valid certificate.
- One command deploys the current code, and the status page shows everything running afterwards.
- From the internet, only the web ports and SSH answer. The database, RabbitMQ and the services don't.
- After a server reboot, Hatch comes back on its own.

## Out of scope

- Production-grade hosting: backups, monitoring, alerting and scaling.
- A custom domain name, until I buy one. A free address that points to the server is used until then.
- Automatic deploys on every commit (CI/CD).

## Demo

Fill this in when the feature is done.

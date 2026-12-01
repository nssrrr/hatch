# <service-name>

> **Status:** not started · **Base package:** `com.hatch.<x>` · **Port:** <port>
> Loaded automatically when working in `services/<service-name>/`. Keep it short and true. Run `/sync-knowledge <service-name>` if it drifts from the code.

## What it does

One paragraph, plain language.

## What it owns

The data this service is the single owner of (tables, secrets). No other service reads it directly.

## Talks to

**Listens to:** events in.

**Publishes:** events out.

**REST endpoints:** what the gateway routes here.

**Calls out to:** external systems.

## Key rules

Business and technical rules that must always hold for this service.

## Gotchas

Things that bit us or will bite us. Add one every time something surprises us.

## Open questions

Things we haven't decided yet. Move them to `claude-kit/decisions.md` once decided.

## Features

Features that changed this service, newest last: `[NNN-slug](../features/NNN-slug/technical.md)`.

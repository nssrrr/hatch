---
name: sync-knowledge
description: Bring a Hatch service's knowledge file (claude-kit/knowledge/<service>.md) back in line with its actual code. Use this when I ask to update, refresh or sync the knowledge or docs for a service, or when you notice a knowledge file says something the code no longer does.
argument-hint: <service name, or "all">
---

# Sync a knowledge file

Service: $ARGUMENTS. With "all", do every file in `claude-kit/knowledge/`.

Knowledge files are what Claude reads before touching a service. A wrong knowledge file is worse than none, because it gets trusted.

## Steps

1. **Read** the knowledge file and the service's code: entities and Flyway migrations, controllers, event listeners and publishers, config, and clients for external systems.
2. **Compare.** List what the code does that the file doesn't mention, and what the file claims that's no longer true.
3. **Update the file.** Keep the sections from `claude-kit/templates/knowledge.md`. Keep it short and factual. Mark anything not built yet as planned. Update the Status line.
4. **Event changes** also go in `claude-kit/knowledge/shared-events.md`.
5. **Don't change code.** If something in the code looks wrong, tell me instead of fixing it here.
6. **Summarise** what changed in a few lines.

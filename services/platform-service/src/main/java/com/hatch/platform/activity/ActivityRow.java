package com.hatch.platform.activity;

import java.time.Instant;
import java.util.UUID;

// An item as the feed query reads it, with the actor's and the bot's names joined in (either may be null)
public record ActivityRow(UUID id, ActivityItem.Kind kind, Instant occurredAt, String actorName, UUID flowId, String flowName, String details) {
}

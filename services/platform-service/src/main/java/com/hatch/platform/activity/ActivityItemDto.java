package com.hatch.platform.activity;

import java.time.Instant;
import java.util.UUID;

// One item of the feed. actor is null when no one did it; flow is null when it isn't about a bot. flow.name is null
// when the bot is gone.
public record ActivityItemDto(UUID id, String kind, Instant occurredAt, Actor actor, FlowRef flow, ActivityDetails details) {

    public record Actor(String name) {
    }

    public record FlowRef(UUID id, String name) {
    }

    static ActivityItemDto from(ActivityRow row, ActivityDetails details) {
        Actor actor = row.actorName() == null ? null : new Actor(row.actorName());
        FlowRef flow = row.flowId() == null ? null : new FlowRef(row.flowId(), row.flowName());
        return new ActivityItemDto(row.id(), row.kind().name(), row.occurredAt(), actor, flow, details);
    }
}

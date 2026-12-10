package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// flow.unpublished: the business turned a flow off. version is the one that was live; it and every older version stop
// starting new runs. Handling it twice changes nothing.
public record FlowUnpublished(UUID eventId, UUID workspaceId, Instant occurredAt, UUID flowId, int version) {

    public static final String ROUTING_KEY = "flow.unpublished";
}

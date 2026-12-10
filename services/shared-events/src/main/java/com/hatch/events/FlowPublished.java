package com.hatch.events;

import com.hatch.events.flow.FlowDefinition;
import java.time.Instant;
import java.util.UUID;

// flow.published: a flow went live as a new version, which never changes after this. It carries the whole definition, so
// flow-engine never has to call back for it. (flowId, version) is the dedupe key; versions count up from 1 per flow.
public record FlowPublished(UUID eventId, UUID workspaceId, Instant occurredAt, UUID flowId, int version, String name, FlowDefinition definition) {

    public static final String ROUTING_KEY = "flow.published";
}

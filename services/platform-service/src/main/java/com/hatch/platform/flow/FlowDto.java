package com.hatch.platform.flow;

import com.hatch.events.flow.FlowDefinition;
import java.time.Instant;
import java.util.UUID;

// A flow as the builder opens it: the draft's definition, and which version is live (null while the bot is off)
record FlowDto(UUID id, String name, FlowDefinition definition, Integer liveVersion, Instant updatedAt) {

    static FlowDto from(Flow flow, FlowDefinition definition) {
        return new FlowDto(flow.getId(), flow.getName(), definition, flow.getLiveVersion(), flow.getUpdatedAt());
    }
}

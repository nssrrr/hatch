package com.hatch.platform.flow;

import java.time.Instant;
import java.util.UUID;

// One card on the Flows page. liveVersion is null while the bot is off.
record FlowSummaryDto(UUID id, String name, boolean live, Integer liveVersion, Instant updatedAt) {

    static FlowSummaryDto from(Flow flow) {
        return new FlowSummaryDto(flow.getId(), flow.getName(), flow.getLiveVersion() != null, flow.getLiveVersion(), flow.getUpdatedAt());
    }
}

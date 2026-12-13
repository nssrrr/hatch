package com.hatch.engine.flow;

import com.hatch.events.flow.FlowDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

// The flows that can run in the current workspace: the live version of each, which a message can start, and any version
// a waiting run started on. Must run inside WorkspaceScope.
@Service
public class LiveFlows {

    private final FlowVersionRepository versions;
    private final JsonMapper jsonMapper;

    LiveFlows(FlowVersionRepository versions, JsonMapper jsonMapper) {
        this.versions = versions;
        this.jsonMapper = jsonMapper;
    }

    // The version a waiting run started on, live or not: a newer version doesn't move waiting runs (decisions.md, 2026-12-10)
    public PublishedFlow published(UUID flowId, int version) {
        FlowVersion stored = versions.findByFlowIdAndVersion(flowId, version).orElseThrow(() -> new IllegalStateException("Flow " + flowId + " version " + version + " isn't stored"));
        return toPublishedFlow(stored);
    }

    // The one published first first, so a message two flows match goes to the older one
    public List<PublishedFlow> inCurrentWorkspace() {
        List<PublishedFlow> live = new ArrayList<>();
        for (FlowVersion version : versions.findAllByLiveTrueOrderByPublishedAtAsc()) live.add(toPublishedFlow(version));
        return live;
    }

    private PublishedFlow toPublishedFlow(FlowVersion version) {
        FlowDefinition definition = jsonMapper.readValue(version.getDefinition(), FlowDefinition.class);
        return new PublishedFlow(version.getFlowId(), version.getVersion(), version.getName(), definition);
    }
}

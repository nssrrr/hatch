package com.hatch.engine.flow;

import com.hatch.events.flow.FlowDefinition;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

// The flows that can start a run in the current workspace: the live version of each, the one published first first, so
// a message two flows match goes to the older one. Must run inside WorkspaceScope.
@Service
public class LiveFlows {

    private final FlowVersionRepository versions;
    private final JsonMapper jsonMapper;

    LiveFlows(FlowVersionRepository versions, JsonMapper jsonMapper) {
        this.versions = versions;
        this.jsonMapper = jsonMapper;
    }

    public List<LiveFlow> inCurrentWorkspace() {
        List<LiveFlow> live = new ArrayList<>();
        for (FlowVersion version : versions.findAllByLiveTrueOrderByPublishedAtAsc()) {
            FlowDefinition definition = jsonMapper.readValue(version.getDefinition(), FlowDefinition.class);
            live.add(new LiveFlow(version.getFlowId(), version.getVersion(), version.getName(), definition));
        }
        return live;
    }
}

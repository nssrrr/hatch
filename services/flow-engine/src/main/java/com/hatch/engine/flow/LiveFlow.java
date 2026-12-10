package com.hatch.engine.flow;

import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.TriggerNode;
import java.util.UUID;

// The live version of one flow, ready to run: what a customer's message can start.
public record LiveFlow(UUID flowId, int version, String name, FlowDefinition definition) {

    // platform-service's checks let a flow go live only with exactly one trigger
    public TriggerNode trigger() {
        for (FlowNode node : definition.nodes()) {
            if (node instanceof TriggerNode trigger) return trigger;
        }
        throw new IllegalStateException("Flow " + flowId + " version " + version + " has no trigger");
    }
}

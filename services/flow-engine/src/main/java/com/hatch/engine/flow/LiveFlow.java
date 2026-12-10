package com.hatch.engine.flow;

import com.hatch.events.flow.AskQuestionNode;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.TriggerNode;
import java.util.UUID;

// A published version of one flow, ready to run: the live one, which a customer's message can start, or the one a
// waiting run started on, which stays its version even after a newer one goes live.
public record LiveFlow(UUID flowId, int version, String name, FlowDefinition definition) {

    // platform-service's checks let a flow go live only with exactly one trigger
    public TriggerNode trigger() {
        for (FlowNode node : definition.nodes()) {
            if (node instanceof TriggerNode trigger) return trigger;
        }
        throw new IllegalStateException("Flow " + flowId + " version " + version + " has no trigger");
    }

    // The question a waiting run waits on. Versions never change, so it's still there.
    public AskQuestionNode question(String nodeId) {
        for (FlowNode node : definition.nodes()) {
            if (node instanceof AskQuestionNode question && question.id().equals(nodeId)) return question;
        }
        throw new IllegalStateException("Flow " + flowId + " version " + version + " has no Ask question " + nodeId);
    }
}

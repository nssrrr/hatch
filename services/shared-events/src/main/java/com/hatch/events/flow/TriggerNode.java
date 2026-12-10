package com.hatch.events.flow;

import java.util.List;

// Where a flow starts. A customer message that matches one of the keywords starts a run. Output port: next.
public record TriggerNode(String id, Position position, List<Keyword> keywords) implements FlowNode {
}

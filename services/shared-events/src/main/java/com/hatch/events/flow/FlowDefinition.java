package com.hatch.events.flow;

import java.util.List;

// A flow as the builder draws it: its steps and the lines between them. An output with no line ends the run there.
public record FlowDefinition(List<FlowNode> nodes, List<FlowEdge> edges) {
}

package com.hatch.events.flow;

// A line on the canvas: from one node's output port to another node. Every node but the trigger has a single input.
public record FlowEdge(String id, String from, String port, String to) {
}

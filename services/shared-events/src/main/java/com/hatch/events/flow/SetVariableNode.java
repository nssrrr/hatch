package com.hatch.events.flow;

// Keeps a value of the business's choosing in the run's variable called variable, and sends nothing. value is filled in
// like a message's text first, so it can use {{contact.name}} or another variable. Output port: next.
public record SetVariableNode(String id, Position position, String variable, String value) implements FlowNode {
}

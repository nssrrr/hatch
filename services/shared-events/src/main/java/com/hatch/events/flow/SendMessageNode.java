package com.hatch.events.flow;

// Sends a free-form text message. text can hold {{contact.name}}, {{contact.phone}} and {{vars.<name>}}. Output port: next.
public record SendMessageNode(String id, Position position, String text) implements FlowNode {
}

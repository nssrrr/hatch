package com.hatch.events.flow;

// Asks the customer something and waits: text is sent like a Send message's (placeholders included), and the customer's
// next text message is kept in the run's variable called variable, then the run carries on. Output port: next.
public record AskQuestionNode(String id, Position position, String text, String variable) implements FlowNode {
}

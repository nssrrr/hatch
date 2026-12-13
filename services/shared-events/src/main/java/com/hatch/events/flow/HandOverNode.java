package com.hatch.events.flow;

// Hands the chat to the business's team: the run ends, and bots stay quiet for this customer on this number until an
// agent hands the chat back. note is for the team, filled in like a message's text, and may be empty. No outputs.
public record HandOverNode(String id, Position position, String note) implements FlowNode {

    public HandOverNode {
        note = note == null ? "" : note;
    }
}

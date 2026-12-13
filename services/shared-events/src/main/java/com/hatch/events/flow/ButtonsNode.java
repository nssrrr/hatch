package com.hatch.events.flow;

import java.util.List;

// Sends text (placeholders included) with up to three reply buttons under it, then waits like an Ask question. The
// customer's tap leaves by the output named after the tapped choice's id; anything else they send leaves by Choice.OTHER.
// What they tapped or typed is kept under variable, when there is one. Output ports: each choice's id, and other.
public record ButtonsNode(String id, Position position, String text, List<Choice> choices, String variable) implements FlowNode {

    public ButtonsNode {
        choices = choices == null ? List.of() : choices;
    }
}

package com.hatch.events.flow;

import java.util.List;

// Sends text with a menu of up to ten choices behind a button labelled buttonLabel, then waits like Buttons: the picked
// choice leaves by the output named after its id, anything else by Choice.OTHER. What was picked or typed is kept under
// variable, when there is one. Output ports: each choice's id, and other.
public record ListNode(String id, Position position, String text, String buttonLabel, List<Choice> choices, String variable) implements FlowNode {

    public ListNode {
        choices = choices == null ? List.of() : choices;
    }
}

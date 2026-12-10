package com.hatch.platform.flow;

// Something that stops a bot going live, written for the user. nodeId is the step to fix, or null for the bot as a whole.
public record FlowProblem(String nodeId, String message) {
}

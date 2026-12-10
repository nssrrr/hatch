package com.hatch.platform.flow;

import java.util.List;
import java.util.UUID;

// Publish refused: the draft has problems. The builder shows each one on its step.
public class FlowProblemsException extends RuntimeException {

    private final List<FlowProblem> problems;

    FlowProblemsException(UUID flowId, List<FlowProblem> problems) {
        super("Flow " + flowId + " can't be published: " + problems.size() + " problem(s)");
        this.problems = List.copyOf(problems);
    }

    public List<FlowProblem> problems() {
        return problems;
    }
}

package com.hatch.engine.run;

import com.hatch.engine.flow.LiveFlow;
import com.hatch.events.MessageReceived;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.TriggerNode;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

// Runs a flow from its trigger: each step runs, then the run follows the line from the output the step left by. An
// output with no line ends the run. In 009 nothing waits, so a run starts and ends inside one incoming message.
@Service
class FlowRunner {

    static final String NEXT = "next";

    // A safety net: platform-service refuses flows that loop, but a run must never spin forever whatever it's given
    static final int MAX_STEPS = 50;

    private static final Logger log = LoggerFactory.getLogger(FlowRunner.class);

    private final FlowRunRepository runs;
    private final SendMessageStep sendMessage;

    FlowRunner(FlowRunRepository runs, SendMessageStep sendMessage) {
        this.runs = runs;
        this.sendMessage = sendMessage;
    }

    // Must run inside WorkspaceScope and the caller's transaction
    void start(LiveFlow flow, MessageReceived message) {
        FlowRun run = runs.save(FlowRun.start(flow, message));
        try {
            walk(flow, message);
            run.completed();
            log.info("Run {} of flow {} version {} completed, started by message {}", run.getId(), flow.flowId(), flow.version(), message.wamid());
        } catch (FlowRunFailedException failure) {
            run.failed(failure.getMessage());
            log.warn("Run {} of flow {} version {} failed, started by message {}: {}", run.getId(), flow.flowId(), flow.version(), message.wamid(), failure.getMessage());
        }
    }

    private void walk(LiveFlow flow, MessageReceived message) {
        Map<String, FlowNode> steps = stepsById(flow.definition());
        Map<Exit, String> lines = linesByExit(flow.definition());
        Exit exit = new Exit(flow.trigger().id(), NEXT);
        for (int step = 1; lines.containsKey(exit); step++) {
            if (step > MAX_STEPS) throw new FlowRunFailedException("Stopped after " + MAX_STEPS + " steps, so the run can't go round in circles");
            FlowNode next = stepAfter(exit, lines, steps);
            exit = new Exit(next.id(), runStep(next, message, step));
        }
    }

    private static FlowNode stepAfter(Exit exit, Map<Exit, String> lines, Map<String, FlowNode> steps) {
        String nextId = lines.get(exit);
        FlowNode next = steps.get(nextId);
        if (next == null) throw new FlowRunFailedException("The line from step " + exit.stepId() + " goes to step " + nextId + ", which isn't in the flow");
        return next;
    }

    private String runStep(FlowNode step, MessageReceived message, int number) {
        return switch (step) {
            case SendMessageNode send -> sendMessage.run(send, message, number);
            case TriggerNode trigger -> throw new FlowRunFailedException("A line goes into trigger " + trigger.id() + ", but a trigger only starts a flow");
        };
    }

    private static Map<String, FlowNode> stepsById(FlowDefinition definition) {
        Map<String, FlowNode> steps = new HashMap<>();
        for (FlowNode node : definition.nodes()) steps.put(node.id(), node);
        return steps;
    }

    // platform-service allows one line per output, so each exit leads to at most one step
    private static Map<Exit, String> linesByExit(FlowDefinition definition) {
        Map<Exit, String> lines = new HashMap<>();
        for (FlowEdge edge : definition.edges()) lines.put(new Exit(edge.from(), edge.port()), edge.to());
        return lines;
    }

    // Where a run leaves a step: the step and the output it left by
    private record Exit(String stepId, String port) {
    }
}

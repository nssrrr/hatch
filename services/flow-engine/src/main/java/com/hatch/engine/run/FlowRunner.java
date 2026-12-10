package com.hatch.engine.run;

import com.hatch.engine.flow.LiveFlow;
import com.hatch.engine.flow.LiveFlows;
import com.hatch.events.MessageReceived;
import com.hatch.events.flow.AskQuestionNode;
import com.hatch.events.flow.ConditionNode;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.SetVariableNode;
import com.hatch.events.flow.TriggerNode;
import java.util.HashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

// Runs flows. A message either starts a run at its flow's trigger or answers the Ask question a run waits on. Either way
// the run goes node by node, following the edge from the output each node left by, until an output has no edge (the run
// is done) or a question has been asked (the run waits for the answer).
// A step is one node run; the *Step classes run one node type each, and MAX_STEPS caps how many run per message.
@Service
class FlowRunner {

    static final String NEXT = "next";

    // A safety net: platform-service refuses loops that never wait, but a run must never spin forever whatever it's given
    static final int MAX_STEPS = 50;

    private static final Logger log = LoggerFactory.getLogger(FlowRunner.class);

    private final FlowRunRepository runs;
    private final LiveFlows liveFlows;
    private final SendMessageStep sendMessage;
    private final AskQuestionStep askQuestion;
    private final ConditionStep condition;
    private final SetVariableStep setVariable;

    FlowRunner(FlowRunRepository runs, LiveFlows liveFlows, SendMessageStep sendMessage, AskQuestionStep askQuestion, ConditionStep condition, SetVariableStep setVariable) {
        this.runs = runs;
        this.liveFlows = liveFlows;
        this.sendMessage = sendMessage;
        this.askQuestion = askQuestion;
        this.condition = condition;
        this.setVariable = setVariable;
    }

    // Must run inside WorkspaceScope and the caller's transaction. Flushed first, so a second active run for the same
    // contact fails on the one-active-run index before it sends anything.
    void start(LiveFlow flow, MessageReceived message) {
        FlowRun run = runs.saveAndFlush(FlowRun.start(flow, message));
        carryOn(run, flow, new Exit(flow.trigger().id(), NEXT), message);
    }

    // Must run inside WorkspaceScope and the caller's transaction, with the run locked
    void resume(FlowRun run, MessageReceived message) {
        LiveFlow flow = liveFlows.version(run.getFlowId(), run.getVersion());
        AskQuestionNode question = flow.question(run.getWaitingNodeId());
        run.answered(question.variable(), message.text());
        carryOn(run, flow, new Exit(question.id(), NEXT), message);
    }

    private void carryOn(FlowRun run, LiveFlow flow, Exit from, MessageReceived message) {
        try {
            walk(run, flow.definition(), from, message);
            log.info("Run {} of flow {} version {} is {} after message {}", run.getId(), flow.flowId(), flow.version(), run.getStatus(), message.wamid());
        } catch (FlowRunFailedException failure) {
            run.failed(failure.getMessage());
            log.warn("Run {} of flow {} version {} failed on message {}: {}", run.getId(), flow.flowId(), flow.version(), message.wamid(), failure.getMessage());
        }
    }

    private void walk(FlowRun run, FlowDefinition definition, Exit from, MessageReceived message) {
        Map<String, FlowNode> nodes = nodesById(definition);
        Map<Exit, String> edges = edgesByExit(definition);
        Exit exit = from;
        int stepNumber = 0;
        while (edges.containsKey(exit)) {
            stepNumber++;
            if (stepNumber > MAX_STEPS) throw new FlowRunFailedException("Stopped after " + MAX_STEPS + " steps, so the run can't go round in circles");
            FlowNode next = nodeAfter(exit, edges, nodes);
            exit = new Exit(next.id(), runNode(next, run, message, stepNumber));
            if (run.isWaiting()) return;
        }
        run.completed();
    }

    private static FlowNode nodeAfter(Exit exit, Map<Exit, String> edges, Map<String, FlowNode> nodes) {
        String nextId = edges.get(exit);
        FlowNode next = nodes.get(nextId);
        if (next == null) throw new FlowRunFailedException("The line from step " + exit.nodeId() + " goes to step " + nextId + ", which isn't in the flow");
        return next;
    }

    private String runNode(FlowNode node, FlowRun run, MessageReceived message, int stepNumber) {
        return switch (node) {
            case SendMessageNode send -> sendMessage.run(send, run, message, stepNumber);
            case AskQuestionNode question -> askQuestion.run(question, run, message, stepNumber);
            case ConditionNode check -> condition.run(check, run);
            case SetVariableNode set -> setVariable.run(set, run, message);
            case TriggerNode trigger -> throw new FlowRunFailedException("A line goes into trigger " + trigger.id() + ", but a trigger only starts a flow");
        };
    }

    private static Map<String, FlowNode> nodesById(FlowDefinition definition) {
        Map<String, FlowNode> nodes = new HashMap<>();
        for (FlowNode node : definition.nodes()) nodes.put(node.id(), node);
        return nodes;
    }

    // platform-service allows one edge per output, so each exit leads to at most one node
    private static Map<Exit, String> edgesByExit(FlowDefinition definition) {
        Map<Exit, String> edges = new HashMap<>();
        for (FlowEdge edge : definition.edges()) edges.put(new Exit(edge.from(), edge.port()), edge.to());
        return edges;
    }

    // Where a run leaves a node: the node and the output it left by
    private record Exit(String nodeId, String port) {
    }
}

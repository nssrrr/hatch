package com.hatch.engine.run;

import com.hatch.engine.flow.PublishedFlow;
import com.hatch.engine.flow.LiveFlows;
import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.events.FlowRunCompleted;
import com.hatch.events.MessageReceived;
import com.hatch.events.flow.AskQuestionNode;
import com.hatch.events.flow.ButtonsNode;
import com.hatch.events.flow.ConditionNode;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.DelayNode;
import com.hatch.events.flow.HandOverNode;
import com.hatch.events.flow.ListNode;
import com.hatch.events.flow.ParseNode;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.SendTemplateNode;
import com.hatch.events.flow.SetVariableNode;
import com.hatch.events.flow.TriggerNode;
import com.hatch.events.flow.WebhookNode;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

// Runs flows. A message either starts a run at its flow's trigger or answers the step a run waits on (an Ask question,
// Buttons, List or a Send template waiting for a tap). Either way the run goes node by node, following the edge from the
// output each node left by, until an output has no edge (the run is done) or a step waits for the customer. A Delay
// makes the run wait for time instead, and DueRuns wakes it to carry on from there. A Webhook makes it wait for the
// business's system: the call's answer wakes it, or DueRuns does at the call's deadline.
// A step is one node run; the *Step classes run one node type each, their run methods return the output the run leaves
// by, and MAX_STEPS caps how many steps run per message.
@Service
class FlowRunner {

    static final String NEXT = "next";

    // A safety net: platform-service refuses loops that never wait, but a run must never spin forever whatever it's given
    static final int MAX_STEPS = 50;

    private static final Logger log = LoggerFactory.getLogger(FlowRunner.class);

    private final FlowRunRepository runs;
    private final LiveFlows liveFlows;
    private final SendMessageStep sendMessageStep;
    private final SendTemplateStep sendTemplateStep;
    private final AskQuestionStep askQuestionStep;
    private final ChoicesStep choicesStep;
    private final ConditionStep conditionStep;
    private final SetVariableStep setVariableStep;
    private final ParseStep parseStep;
    private final HandOverStep handOverStep;
    private final DelayStep delayStep;
    private final WebhookStep webhookStep;
    private final RabbitTemplate events;

    FlowRunner(FlowRunRepository runs, LiveFlows liveFlows, SendMessageStep sendMessageStep, SendTemplateStep sendTemplateStep, AskQuestionStep askQuestionStep, ChoicesStep choicesStep, ConditionStep conditionStep, SetVariableStep setVariableStep, ParseStep parseStep, HandOverStep handOverStep, DelayStep delayStep, WebhookStep webhookStep, RabbitTemplate events) {
        this.runs = runs;
        this.liveFlows = liveFlows;
        this.sendMessageStep = sendMessageStep;
        this.sendTemplateStep = sendTemplateStep;
        this.askQuestionStep = askQuestionStep;
        this.choicesStep = choicesStep;
        this.conditionStep = conditionStep;
        this.setVariableStep = setVariableStep;
        this.parseStep = parseStep;
        this.handOverStep = handOverStep;
        this.delayStep = delayStep;
        this.webhookStep = webhookStep;
        this.events = events;
    }

    // Must run inside WorkspaceScope and the caller's transaction. Flushed first, so a second active run for the same
    // contact fails on the one-active-run index before it sends anything.
    void start(PublishedFlow flow, MessageReceived message) {
        FlowRun run = runs.saveAndFlush(FlowRun.start(flow, message));
        carryOn(run, flow, new Exit(flow.trigger().id(), NEXT), message);
    }

    // Must run inside WorkspaceScope and the caller's transaction, with the run locked
    void resume(FlowRun run, MessageReceived message) {
        PublishedFlow flow = liveFlows.published(run.getFlowId(), run.getVersion());
        FlowNode waiting = flow.waitingStep(run.getWaitingNodeId());
        String port = answer(waiting, run, message);
        carryOn(run, flow, new Exit(waiting.id(), port), message);
    }

    // Must run inside WorkspaceScope and the caller's transaction, with the run locked and its wake time passed: a Delay is
    // over, or a Webhook's call didn't answer in time
    void wake(FlowRun run) {
        PublishedFlow flow = liveFlows.published(run.getFlowId(), run.getVersion());
        FlowNode sleptOn = flow.waitingStep(run.getWaitingNodeId());
        String port = sleptOn instanceof WebhookNode ? WebhookNode.DIDNT_WORK : NEXT;
        wakeBy(run, flow, port);
    }

    // Must run inside WorkspaceScope and the caller's transaction, with the run locked and still asleep on the Webhook
    // that answered. port is worked or didntWork; kept, the values saved from its answer.
    void webhookAnswered(FlowRun run, String port, Map<String, String> kept) {
        PublishedFlow flow = liveFlows.published(run.getFlowId(), run.getVersion());
        for (Map.Entry<String, String> value : kept.entrySet()) run.keep(value.getKey(), value.getValue());
        wakeBy(run, flow, port);
    }

    private void wakeBy(FlowRun run, PublishedFlow flow, String port) {
        // Both read before woke(), which clears the step the run slept on and its wake time
        MessageReceived wake = run.wakeMessage();
        Exit from = new Exit(run.getWaitingNodeId(), port);
        run.woke();
        carryOn(run, flow, from, wake);
    }

    // Keeps the answer where the waiting step says, and returns the output the run leaves the step by
    private static String answer(FlowNode waiting, FlowRun run, MessageReceived message) {
        return switch (waiting) {
            case AskQuestionNode question -> answered(question, run, message);
            case ButtonsNode buttons -> chose(ChoicesStep.exitFor(buttons.id(), buttons.choices(), message), buttons.variable(), run, message);
            case ListNode list -> chose(ChoicesStep.exitFor(list.id(), list.choices(), message), list.variable(), run, message);
            case SendTemplateNode template -> chose(SendTemplateStep.exitFor(template, message), template.variable(), run, message);
            default -> throw new IllegalStateException("Run " + run.getId() + " waits on step " + waiting.id() + ", which doesn't wait for an answer");
        };
    }

    private static String answered(AskQuestionNode question, FlowRun run, MessageReceived message) {
        run.answered(question.variable(), message.text());
        return NEXT;
    }

    // A step with choices keeps what was picked or typed only when it names a variable, and leaves by port
    private static String chose(String port, String variable, FlowRun run, MessageReceived message) {
        run.resumed();
        if (variable != null && !variable.isBlank()) run.keep(variable, message.text());
        return port;
    }

    private void carryOn(FlowRun run, PublishedFlow flow, Exit from, MessageReceived message) {
        try {
            walk(run, flow, from, message);
            log.info("Run {} of flow {} version {} is {} after message {}", run.getId(), flow.flowId(), flow.version(), run.getStatus(), message.wamid());
        } catch (FlowRunFailedException failure) {
            run.failed(failure.getMessage());
            log.warn("Run {} of flow {} version {} failed on message {}: {}", run.getId(), flow.flowId(), flow.version(), message.wamid(), failure.getMessage());
        }
    }

    private void walk(FlowRun run, PublishedFlow flow, Exit from, MessageReceived message) {
        Map<String, FlowNode> nodes = nodesById(flow.definition());
        Map<Exit, String> edges = edgesByExit(flow.definition());
        Exit exit = from;
        int stepNumber = 0;
        while (edges.containsKey(exit)) {
            stepNumber++;
            if (stepNumber > MAX_STEPS) throw new FlowRunFailedException("Stopped after " + MAX_STEPS + " steps, so the run can't go round in circles");
            FlowNode next = nodeAfter(exit, edges, nodes);
            exit = new Exit(next.id(), runNode(next, run, flow, message, stepNumber));
            if (run.isWaiting()) return;
        }
        run.completed();
        announceCompleted(run, flow, message);
    }

    // Before the commit, like every event the engine sends: if it can't go out, the message is tried again
    private void announceCompleted(FlowRun run, PublishedFlow flow, MessageReceived message) {
        FlowRunCompleted completed = new FlowRunCompleted(UUID.randomUUID(), message.workspaceId(), Instant.now(), flow.flowId(), flow.version(), run.getId());
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, FlowRunCompleted.ROUTING_KEY, completed);
    }

    private static FlowNode nodeAfter(Exit exit, Map<Exit, String> edges, Map<String, FlowNode> nodes) {
        String nextId = edges.get(exit);
        FlowNode next = nodes.get(nextId);
        if (next == null) throw new FlowRunFailedException("The line from step " + exit.nodeId() + " goes to step " + nextId + ", which isn't in the flow");
        return next;
    }

    private String runNode(FlowNode node, FlowRun run, PublishedFlow flow, MessageReceived message, int stepNumber) {
        return switch (node) {
            case SendMessageNode sendMessage -> sendMessageStep.run(sendMessage, run, message, stepNumber);
            case SendTemplateNode sendTemplate -> sendTemplateStep.run(sendTemplate, run, message, stepNumber);
            case AskQuestionNode question -> askQuestionStep.run(question, run, message, stepNumber);
            case ButtonsNode buttons -> choicesStep.runButtons(buttons, run, message, stepNumber);
            case ListNode list -> choicesStep.runList(list, run, message, stepNumber);
            case ConditionNode condition -> conditionStep.run(condition, run);
            case SetVariableNode setVariable -> setVariableStep.run(setVariable, run, message);
            case ParseNode parse -> parseStep.run(parse, run);
            case HandOverNode handOver -> handOverStep.run(handOver, run, flow, message);
            case DelayNode delay -> delayStep.run(delay, run);
            case WebhookNode webhook -> webhookStep.run(webhook, run, flow, message);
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

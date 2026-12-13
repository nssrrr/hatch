package com.hatch.platform.flow;

import com.hatch.events.flow.AskQuestionNode;
import com.hatch.events.flow.ButtonsNode;
import com.hatch.events.flow.ListNode;
import com.hatch.events.flow.SendTemplateNode;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.TriggerNode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// The paths through a flow, for FlowChecker: every step must be reachable from the trigger, and a loop must pass through
// a step that waits for the customer (Ask question, Buttons, List, a Send template waiting for a tap; decisions.md, 2026-12-10).
// A Delay waits for time, not for the customer, so it doesn't count.
final class FlowPaths {

    private final Map<String, FlowNode> nodesById;
    private final Map<String, List<String>> nextNodes;
    private final Set<String> reached = new HashSet<>();
    private final List<FlowProblem> problems = new ArrayList<>();

    private FlowPaths(Map<String, FlowNode> nodesById, Map<String, List<String>> nextNodes) {
        this.nodesById = nodesById;
        this.nextNodes = nextNodes;
    }

    // nextNodes: each node's ID to the IDs its edges lead to
    static List<FlowProblem> check(Map<String, FlowNode> nodesById, Map<String, List<String>> nextNodes, String triggerId) {
        FlowPaths paths = new FlowPaths(nodesById, nextNodes);
        paths.markReached(triggerId);
        for (FlowNode node : nodesById.values()) paths.checkReached(node);
        paths.findLoops(triggerId);
        return paths.problems;
    }

    private void markReached(String nodeId) {
        if (!reached.add(nodeId)) return;
        for (String next : nextNodes.getOrDefault(nodeId, List.of())) markReached(next);
    }

    private void checkReached(FlowNode node) {
        if (node instanceof TriggerNode) return;
        if (reached.contains(node.id())) return;
        problems.add(new FlowProblem(node.id(), "This step never runs: connect it or delete it."));
    }

    // Without a waiting step on a loop, the bot would send messages until the engine's step cap. So loops are looked for
    // depth first with the edges out of waiting steps left out, from the trigger and then from every node it reaches.
    private void findLoops(String start) {
        Set<String> done = new HashSet<>();
        walkFrom(start, new HashSet<>(), done);
        for (String nodeId : nodesById.keySet()) {
            if (!reached.contains(nodeId)) continue;
            walkFrom(nodeId, new HashSet<>(), done);
        }
    }

    private void walkFrom(String nodeId, Set<String> path, Set<String> done) {
        if (done.contains(nodeId)) return;
        path.add(nodeId);
        for (String next : nextWithoutWaiting(nodeId)) walkTo(nodeId, next, path, done);
        path.remove(nodeId);
        done.add(nodeId);
    }

    private void walkTo(String from, String next, Set<String> path, Set<String> done) {
        if (path.contains(next)) {
            problems.add(new FlowProblem(from, "This step leads back to an earlier one without waiting for the customer, so the bot would go round in circles."));
            return;
        }
        walkFrom(next, path, done);
    }

    private List<String> nextWithoutWaiting(String nodeId) {
        FlowNode node = nodesById.get(nodeId);
        if (node instanceof AskQuestionNode || node instanceof ButtonsNode || node instanceof ListNode) return List.of();
        if (node instanceof SendTemplateNode template && template.waitForTap()) return List.of();
        return nextNodes.getOrDefault(nodeId, List.of());
    }
}

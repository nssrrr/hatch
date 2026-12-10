package com.hatch.platform.flow;

import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.TriggerNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

// Whether a draft can go live. Each problem points at the step to fix, so the builder can highlight it. The builder
// already stops some of these (lines into the trigger, two lines from one output), but the draft comes from the browser,
// so they're checked again here.
class FlowChecker {

    // WhatsApp's limit for a text message
    static final int MAX_TEXT_LENGTH = 4096;

    private static final String NEXT = "next";

    private final FlowDefinition definition;
    private final Map<String, String> keywordsInUse;
    private final Map<String, FlowNode> nodesById = new LinkedHashMap<>();
    private final Map<String, List<String>> nextSteps = new HashMap<>();
    private final Set<String> usedOutputs = new HashSet<>();
    private final Set<String> reached = new HashSet<>();
    private final List<FlowProblem> problems = new ArrayList<>();

    private FlowChecker(FlowDefinition definition, Map<String, String> keywordsInUse) {
        this.definition = definition;
        this.keywordsInUse = keywordsInUse;
    }

    // keywordsInUse: the keywords of the workspace's other live bots, normalized(), each with the name of its bot
    static List<FlowProblem> check(FlowDefinition definition, Map<String, String> keywordsInUse) {
        FlowChecker checker = new FlowChecker(definition, keywordsInUse);
        checker.checkAll();
        return checker.problems;
    }

    // How keywords are compared, here and when the engine matches a customer's message: trimmed, case ignored
    static String normalized(String keyword) {
        return keyword.strip().toLowerCase(Locale.ROOT);
    }

    // The ports a step's lines can leave from. 010's Condition adds one with "yes" and "no".
    static List<String> outputsOf(FlowNode node) {
        return switch (node) {
            case TriggerNode trigger -> List.of(NEXT);
            case SendMessageNode message -> List.of(NEXT);
        };
    }

    private void checkAll() {
        for (FlowNode node : definition.nodes()) addNode(node);
        for (FlowEdge edge : definition.edges()) addEdge(edge);
        List<TriggerNode> triggers = triggers();
        if (triggers.isEmpty()) {
            problem(null, "Your bot needs a trigger to start from.");
            return;
        }
        for (TriggerNode extra : triggers.subList(1, triggers.size())) problem(extra.id(), "A bot has only one trigger. Delete this one.");
        for (FlowNode node : nodesById.values()) checkStep(node);
        walkFrom(triggers.getFirst().id(), new HashSet<>());
        for (FlowNode node : nodesById.values()) checkReached(node);
    }

    private void addNode(FlowNode node) {
        if (nodesById.containsKey(node.id())) {
            problem(node.id(), "Two steps have the same ID. Delete this one and add it again.");
            return;
        }
        nodesById.put(node.id(), node);
    }

    private void addEdge(FlowEdge edge) {
        FlowNode from = nodesById.get(edge.from());
        FlowNode to = nodesById.get(edge.to());
        if (from == null) {
            problem(null, "A line starts at a step that isn't there any more. Delete the line.");
            return;
        }
        if (to == null) {
            problem(from.id(), "A line from this step goes to a step that isn't there any more. Delete the line.");
            return;
        }
        if (!outputsOf(from).contains(edge.port())) {
            problem(from.id(), "A line leaves this step from an output it doesn't have. Delete the line.");
            return;
        }
        if (to instanceof TriggerNode) {
            problem(from.id(), "A line from this step goes into the trigger. The trigger only starts the bot.");
            return;
        }
        if (!usedOutputs.add(from.id() + "." + edge.port())) {
            problem(from.id(), "This step has two lines from one output. Keep one.");
            return;
        }
        nextSteps.computeIfAbsent(from.id(), id -> new ArrayList<>()).add(to.id());
    }

    private List<TriggerNode> triggers() {
        List<TriggerNode> triggers = new ArrayList<>();
        for (FlowNode node : nodesById.values()) {
            if (node instanceof TriggerNode trigger) triggers.add(trigger);
        }
        return triggers;
    }

    private void checkStep(FlowNode node) {
        switch (node) {
            case TriggerNode trigger -> checkTrigger(trigger);
            case SendMessageNode message -> checkMessage(message);
        }
    }

    private void checkTrigger(TriggerNode trigger) {
        List<Keyword> keywords = nonBlank(trigger.keywords());
        if (keywords.isEmpty()) problem(trigger.id(), "Add a word that starts your bot.");
        for (Keyword keyword : keywords) checkKeyword(trigger, keyword);
        if (!nextSteps.containsKey(trigger.id())) problem(trigger.id(), "Connect a step after the trigger, so your bot has something to do.");
    }

    private void checkKeyword(TriggerNode trigger, Keyword keyword) {
        if (keyword.match() == null) problem(trigger.id(), "Choose whether '" + keyword.text().strip() + "' has to be the whole message or only part of it.");
        String otherBot = keywordsInUse.get(normalized(keyword.text()));
        if (otherBot == null) return;
        problem(trigger.id(), "'" + keyword.text().strip() + "' already starts " + otherBot + ".");
    }

    private void checkMessage(SendMessageNode message) {
        String text = message.text();
        if (text == null || text.isBlank()) {
            problem(message.id(), "Type the message this step sends.");
            return;
        }
        if (text.length() > MAX_TEXT_LENGTH) problem(message.id(), "A message can be at most " + MAX_TEXT_LENGTH + " characters.");
    }

    // Depth first from the trigger. Every step it reaches runs at some point; a line back to a step still on the current
    // path is a loop. Nothing waits for the customer yet, so a loop would only send messages until the engine's step cap.
    private void walkFrom(String nodeId, Set<String> path) {
        path.add(nodeId);
        for (String next : nextSteps.getOrDefault(nodeId, List.of())) walkTo(nodeId, next, path);
        path.remove(nodeId);
        reached.add(nodeId);
    }

    private void walkTo(String from, String next, Set<String> path) {
        if (path.contains(next)) {
            problem(from, "This step leads back to an earlier one, so the bot would go round in circles.");
            return;
        }
        if (reached.contains(next)) return;
        walkFrom(next, path);
    }

    private void checkReached(FlowNode node) {
        if (node instanceof TriggerNode) return;
        if (reached.contains(node.id())) return;
        problem(node.id(), "This step never runs: connect it or delete it.");
    }

    private void problem(String nodeId, String message) {
        problems.add(new FlowProblem(nodeId, message));
    }

    private static List<Keyword> nonBlank(List<Keyword> keywords) {
        if (keywords == null) return List.of();
        List<Keyword> nonBlank = new ArrayList<>();
        for (Keyword keyword : keywords) {
            if (keyword != null && keyword.text() != null && !keyword.text().isBlank()) nonBlank.add(keyword);
        }
        return nonBlank;
    }
}

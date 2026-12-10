package com.hatch.platform.flow;

import com.hatch.events.flow.AskQuestionNode;
import com.hatch.events.flow.ConditionNode;
import com.hatch.events.flow.ConditionNode.Operator;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.SetVariableNode;
import com.hatch.events.flow.TriggerNode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Whether a draft can go live. Each problem points at the node to fix, so the builder can highlight it. The builder
// already stops some of these (edges into the trigger, two edges from one output), but the draft comes from the browser,
// so they're checked again here.
class FlowChecker {

    // WhatsApp's limit for a text message
    static final int MAX_MESSAGE_LENGTH = 4096;

    // The most answers one bot can keep, so a run's variables stay small
    static final int MAX_VARIABLES = 50;

    // The engine keeps at most this much of any value (FlowRun.MAX_VALUE_LENGTH)
    static final int MAX_VALUE_LENGTH = 1000;

    private static final String NEXT = "next";
    private static final String YES = "yes";
    private static final String NO = "no";

    // An answer's name, as {{vars.<name>}} uses it
    private static final Pattern VARIABLE_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,39}");
    private static final Pattern VARIABLE_IN_TEXT = Pattern.compile("\\{\\{vars\\.([^}]*)}}");
    // What a Condition compares a number with: the engine reads the same shape out of the customer's answer
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?");

    private final FlowDefinition definition;
    private final Map<String, String> keywordsInUse;
    private final Map<String, FlowNode> nodesById = new LinkedHashMap<>();
    private final Map<String, List<String>> nextNodes = new HashMap<>();
    private final Set<String> usedOutputs = new HashSet<>();
    private final Set<String> reached = new HashSet<>();
    private final Set<String> keptVariables = new LinkedHashSet<>();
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

    // The ports a node's edges can leave from
    static List<String> outputsOf(FlowNode node) {
        return switch (node) {
            case TriggerNode trigger -> List.of(NEXT);
            case SendMessageNode message -> List.of(NEXT);
            case AskQuestionNode question -> List.of(NEXT);
            case ConditionNode condition -> List.of(YES, NO);
            case SetVariableNode set -> List.of(NEXT);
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
        for (FlowNode node : nodesById.values()) checkNode(node);
        checkVariablesUsed();
        String start = triggers.getFirst().id();
        markReached(start);
        for (FlowNode node : nodesById.values()) checkReached(node);
        findLoops(start);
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
        nextNodes.computeIfAbsent(from.id(), id -> new ArrayList<>()).add(to.id());
    }

    private List<TriggerNode> triggers() {
        List<TriggerNode> triggers = new ArrayList<>();
        for (FlowNode node : nodesById.values()) {
            if (node instanceof TriggerNode trigger) triggers.add(trigger);
        }
        return triggers;
    }

    private void checkNode(FlowNode node) {
        switch (node) {
            case TriggerNode trigger -> checkTrigger(trigger);
            case SendMessageNode message -> checkMessage(message);
            case AskQuestionNode question -> checkQuestion(question);
            case ConditionNode condition -> checkCondition(condition);
            case SetVariableNode set -> checkSetVariable(set);
        }
    }

    private void checkTrigger(TriggerNode trigger) {
        List<Keyword> keywords = nonBlank(trigger.keywords());
        if (keywords.isEmpty()) problem(trigger.id(), "Add a word that starts your bot.");
        for (Keyword keyword : keywords) checkKeyword(trigger, keyword);
        if (!nextNodes.containsKey(trigger.id())) problem(trigger.id(), "Connect a step after the trigger, so your bot has something to do.");
    }

    private void checkKeyword(TriggerNode trigger, Keyword keyword) {
        if (keyword.match() == null) problem(trigger.id(), "Choose whether '" + keyword.text().strip() + "' has to be the whole message or only part of it.");
        String otherBot = keywordsInUse.get(normalized(keyword.text()));
        if (otherBot == null) return;
        problem(trigger.id(), "'" + keyword.text().strip() + "' already starts " + otherBot + ".");
    }

    private void checkMessage(SendMessageNode message) {
        checkText(message.id(), message.text(), "Type the message this step sends.");
    }

    private void checkQuestion(AskQuestionNode question) {
        checkText(question.id(), question.text(), "Type the question this step asks.");
        checkVariableName(question.id(), question.variable(), "Name the answer, so later steps can use it.", "An answer's name uses only letters, digits and _, starts with a letter, and is at most 40 characters.");
    }

    private void checkCondition(ConditionNode condition) {
        if (condition.variable() == null || condition.variable().isBlank()) problem(condition.id(), "Pick the answer this step checks.");
        Operator operator = condition.operator();
        if (operator == null) {
            problem(condition.id(), "Choose how this step compares the answer.");
            return;
        }
        if (operator == Operator.IS_EMPTY || operator == Operator.IS_NOT_EMPTY) return;
        String value = condition.value();
        if (value == null || value.isBlank()) {
            problem(condition.id(), "Type what the answer is compared with.");
            return;
        }
        boolean comparesNumbers = operator == Operator.GREATER_THAN || operator == Operator.LESS_THAN;
        if (comparesNumbers && !NUMBER.matcher(value.strip()).matches()) problem(condition.id(), "Type a number to compare the answer with, like 8 or 2.5.");
    }

    private void checkSetVariable(SetVariableNode set) {
        checkVariableName(set.id(), set.variable(), "Name the value, so later steps can use it.", "A value's name uses only letters, digits and _, starts with a letter, and is at most 40 characters.");
        if (set.value() == null || set.value().isBlank()) {
            problem(set.id(), "Type the value this step keeps.");
            return;
        }
        if (set.value().length() > MAX_VALUE_LENGTH) problem(set.id(), "A value can be at most " + MAX_VALUE_LENGTH + " characters.");
    }

    private void checkText(String nodeId, String text, String whenMissing) {
        if (text == null || text.isBlank()) {
            problem(nodeId, whenMissing);
            return;
        }
        if (text.length() > MAX_MESSAGE_LENGTH) problem(nodeId, "A message can be at most " + MAX_MESSAGE_LENGTH + " characters.");
    }

    private void checkVariableName(String nodeId, String variable, String whenMissing, String whenInvalid) {
        if (variable == null || variable.isBlank()) {
            problem(nodeId, whenMissing);
            return;
        }
        if (!VARIABLE_NAME.matcher(variable).matches()) {
            problem(nodeId, whenInvalid);
            return;
        }
        keptVariables.add(variable);
    }

    // {{vars.<name>}} in a text needs a step that keeps something under that name. Whether it's kept before the text is
    // sent isn't checked: the engine sends an unset one as nothing.
    private void checkVariablesUsed() {
        if (keptVariables.size() > MAX_VARIABLES) problem(null, "A bot can keep at most " + MAX_VARIABLES + " answers.");
        for (FlowNode node : nodesById.values()) {
            checkVariablesIn(node.id(), textOf(node));
            checkVariableKept(node.id(), variableComparedBy(node));
        }
    }

    private void checkVariableKept(String nodeId, String variable) {
        if (variable == null || variable.isBlank()) return;
        if (keptVariables.contains(variable)) return;
        problem(nodeId, "No step keeps a value called " + variable + ".");
    }

    private static String variableComparedBy(FlowNode node) {
        return node instanceof ConditionNode condition ? condition.variable() : null;
    }

    private void checkVariablesIn(String nodeId, String text) {
        if (text == null) return;
        Set<String> missing = new LinkedHashSet<>();
        Matcher used = VARIABLE_IN_TEXT.matcher(text);
        while (used.find()) {
            if (!keptVariables.contains(used.group(1))) missing.add(used.group(1));
        }
        for (String name : missing) problem(nodeId, "No step keeps a value called " + name + ".");
    }

    private static String textOf(FlowNode node) {
        return switch (node) {
            case TriggerNode trigger -> null;
            case SendMessageNode message -> message.text();
            case AskQuestionNode question -> question.text();
            case ConditionNode condition -> null;
            case SetVariableNode set -> set.value();
        };
    }

    // Every node the trigger leads to runs at some point
    private void markReached(String nodeId) {
        if (!reached.add(nodeId)) return;
        for (String next : nextNodes.getOrDefault(nodeId, List.of())) markReached(next);
    }

    // A loop is fine when an Ask question is on it: the run stops there each time round until the customer answers.
    // Without one, the bot would send messages until the engine's step cap. So loops are looked for depth first with the
    // edges out of Ask questions left out, from the trigger and then from every node it reaches.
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
            problem(from, "This step leads back to an earlier one without waiting for the customer, so the bot would go round in circles.");
            return;
        }
        walkFrom(next, path, done);
    }

    private List<String> nextWithoutWaiting(String nodeId) {
        if (nodesById.get(nodeId) instanceof AskQuestionNode) return List.of();
        return nextNodes.getOrDefault(nodeId, List.of());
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

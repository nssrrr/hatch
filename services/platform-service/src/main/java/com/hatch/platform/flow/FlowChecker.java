package com.hatch.platform.flow;

import com.hatch.events.flow.AskQuestionNode;
import com.hatch.events.flow.ButtonsNode;
import com.hatch.events.flow.Choice;
import com.hatch.events.flow.ConditionNode;
import com.hatch.events.flow.ConditionNode.Operator;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.DelayNode;
import com.hatch.events.flow.HandOverNode;
import com.hatch.events.flow.ListNode;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.ParseNode;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.SendTemplateNode;
import com.hatch.events.flow.SetVariableNode;
import com.hatch.events.flow.TriggerNode;
import com.hatch.events.flow.WebhookNode;
import java.net.URI;
import java.time.Duration;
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
    private static final String FOUND = "found";
    private static final String NOT_FOUND = "notFound";

    // An answer's name, as {{vars.<name>}} uses it
    private static final Pattern VARIABLE_NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,39}");
    private static final Pattern VARIABLE_IN_TEXT = Pattern.compile("\\{\\{vars\\.([^}]*)}}");
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{([^}]*)}}");
    private static final Set<String> CONTACT_FIELDS = Set.of("contact.name", "contact.phone");
    // What a Condition compares a number with: the engine reads the same shape out of the customer's answer
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?");

    // Meta's limits for reply buttons and lists
    static final int MAX_CHOICES_TEXT_LENGTH = 1024;
    static final int MAX_BUTTONS = 3;
    static final int MAX_BUTTON_TITLE_LENGTH = 20;
    static final int MAX_LIST_CHOICES = 10;
    static final int MAX_LIST_TITLE_LENGTH = 24;
    static final int MAX_LIST_BUTTON_LABEL_LENGTH = 20;
    static final int MAX_DESCRIPTION_LENGTH = 72;

    // A note the inbox shows in the chat's banner, so a sentence or two
    static final int MAX_NOTE_LENGTH = 500;

    // Long enough for a reminder, short enough that a run never outlives the customer's 24-hour window by more than a day
    static final Duration MIN_DELAY = Duration.ofMinutes(1);
    static final Duration MAX_DELAY = Duration.ofHours(24);

    // Browsers and servers handle at least this much; a longer address is almost certainly pasted wrong
    static final int MAX_URL_LENGTH = 2000;

    // A handful of values per answer; more is a sign the answer should be shaped on the business's side
    static final int MAX_SAVES = 10;
    // Names and list positions between dots, like order.items.0.name. No spaces: a key with one can't be reached.
    private static final Pattern ANSWER_PATH = Pattern.compile("[^.\\s]{1,100}(\\.[^.\\s]{1,100}){0,19}");

    // A choice's ID names its output, so it can't be other's. The builder makes them; only a broken flow has others.
    private static final Pattern CHOICE_ID = Pattern.compile("[A-Za-z0-9_-]{1,40}");
    // A template's variables, {{1}}, {{2}}…, counted like the connector counts them before sending
    private static final Pattern TEMPLATE_VARIABLE = Pattern.compile("\\{\\{(\\d+)}}");

    private final FlowDefinition definition;
    private final Map<String, String> keywordsInUse;
    private final Map<String, FlowNode> nodesById = new LinkedHashMap<>();
    private final Map<String, List<String>> nextNodes = new HashMap<>();
    private final Set<String> usedOutputs = new HashSet<>();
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
            case SendTemplateNode template -> template.waitForTap() ? quickReplyOutputs(template) : List.of(NEXT);
            case AskQuestionNode question -> List.of(NEXT);
            case ButtonsNode buttons -> choiceOutputs(buttons.choices());
            case ListNode list -> choiceOutputs(list.choices());
            case ConditionNode condition -> List.of(YES, NO);
            case SetVariableNode set -> List.of(NEXT);
            case ParseNode parse -> List.of(FOUND, NOT_FOUND);
            case HandOverNode handOver -> List.of();
            case DelayNode delay -> List.of(NEXT);
            case WebhookNode webhook -> List.of(WebhookNode.WORKED, WebhookNode.DIDNT_WORK);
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
        problems.addAll(FlowPaths.check(nodesById, nextNodes, start));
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
            case SendTemplateNode template -> checkTemplate(template);
            case AskQuestionNode question -> checkQuestion(question);
            case ButtonsNode buttons -> checkButtons(buttons);
            case ListNode list -> checkList(list);
            case ConditionNode condition -> checkCondition(condition);
            case SetVariableNode set -> checkSetVariable(set);
            case ParseNode parse -> checkParse(parse);
            case HandOverNode handOver -> checkHandOver(handOver);
            case DelayNode delay -> checkDelay(delay);
            case WebhookNode webhook -> checkWebhook(webhook);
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

    // Whether the template is still approved is the connector's check when it sends: it can change after publishing anyway
    private void checkTemplate(SendTemplateNode template) {
        if (isBlank(template.templateName()) || isBlank(template.language()) || isBlank(template.body())) {
            problem(template.id(), "Pick the template this step sends.");
            return;
        }
        checkTemplateValues(template.id(), "header", variableCount(template.header()), template.headerValues());
        checkTemplateValues(template.id(), "message", variableCount(template.body()), template.bodyValues());
        if (template.waitForTap()) checkWaitForTap(template);
    }

    // One output per quick reply, named by its text (what a tap sends back), and other for anything the customer types
    private static List<String> quickReplyOutputs(SendTemplateNode template) {
        List<String> outputs = new ArrayList<>(template.quickReplies());
        outputs.add(Choice.OTHER);
        return outputs;
    }

    private void checkWaitForTap(SendTemplateNode template) {
        if (template.quickReplies().isEmpty()) problem(template.id(), "This template has no quick replies to wait for. Turn off “Wait for a tap”, or pick another template.");
        if (template.quickReplies().contains(Choice.OTHER)) problem(template.id(), "A quick reply called “other” can’t have its own way out. Turn off “Wait for a tap”, or pick another template.");
        if (!isBlank(template.variable())) checkVariableName(template.id(), template.variable(), null, "A tapped reply's name uses only letters, digits and _, starts with a letter, and is at most 40 characters.");
    }

    private void checkTemplateValues(String nodeId, String part, int count, List<String> values) {
        if (values.size() > count) {
            problem(nodeId, "This step fills in more blanks than the template's " + part + " has. Pick the template again.");
            return;
        }
        for (int n = 1; n <= count; n++) checkTemplateValue(nodeId, part, n, n <= values.size() ? values.get(n - 1) : null);
    }

    private void checkTemplateValue(String nodeId, String part, int n, String value) {
        if (isBlank(value)) {
            problem(nodeId, "Fill in {{" + n + "}} in the template's " + part + ".");
            return;
        }
        if (value.length() > MAX_VALUE_LENGTH) problem(nodeId, "What fills in {{" + n + "}} can be at most " + MAX_VALUE_LENGTH + " characters.");
    }

    private static int variableCount(String text) {
        if (text == null) return 0;
        Set<String> numbers = new HashSet<>();
        Matcher found = TEMPLATE_VARIABLE.matcher(text);
        while (found.find()) numbers.add(found.group(1));
        return numbers.size();
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private void checkQuestion(AskQuestionNode question) {
        checkText(question.id(), question.text(), "Type the question this step asks.");
        checkVariableName(question.id(), question.variable(), "Name the answer, so later steps can use it.", "An answer's name uses only letters, digits and _, starts with a letter, and is at most 40 characters.");
    }

    // One output per choice, by its ID, and other for anything the customer types
    private static List<String> choiceOutputs(List<Choice> choices) {
        List<String> outputs = new ArrayList<>();
        for (Choice choice : choices) outputs.add(choice.id());
        outputs.add(Choice.OTHER);
        return outputs;
    }

    private void checkButtons(ButtonsNode buttons) {
        checkTextAbove(buttons.id(), buttons.text(), "buttons");
        if (buttons.choices().isEmpty()) problem(buttons.id(), "Add at least one button.");
        if (buttons.choices().size() > MAX_BUTTONS) problem(buttons.id(), "A step can have at most " + MAX_BUTTONS + " buttons.");
        checkChoices(buttons.id(), buttons.choices(), "button", MAX_BUTTON_TITLE_LENGTH);
        if (!isBlank(buttons.variable())) checkVariableName(buttons.id(), buttons.variable(), null, "A tapped button's name uses only letters, digits and _, starts with a letter, and is at most 40 characters.");
    }

    private void checkList(ListNode list) {
        checkTextAbove(list.id(), list.text(), "list");
        checkListButtonLabel(list);
        if (list.choices().isEmpty()) problem(list.id(), "Add at least one choice.");
        if (list.choices().size() > MAX_LIST_CHOICES) problem(list.id(), "A list can have at most " + MAX_LIST_CHOICES + " choices.");
        checkChoices(list.id(), list.choices(), "choice", MAX_LIST_TITLE_LENGTH);
        if (!isBlank(list.variable())) checkVariableName(list.id(), list.variable(), null, "A picked choice's name uses only letters, digits and _, starts with a letter, and is at most 40 characters.");
    }

    // what: "buttons" or "list", the thing the message sits above
    private void checkTextAbove(String nodeId, String text, String what) {
        if (isBlank(text)) {
            problem(nodeId, "Type the message above the " + what + ".");
            return;
        }
        if (text.length() > MAX_CHOICES_TEXT_LENGTH) problem(nodeId, "The message above the " + what + " can be at most " + MAX_CHOICES_TEXT_LENGTH + " characters.");
    }

    private void checkListButtonLabel(ListNode list) {
        if (isBlank(list.buttonLabel())) {
            problem(list.id(), "Name the button that opens the list.");
            return;
        }
        if (list.buttonLabel().length() > MAX_LIST_BUTTON_LABEL_LENGTH) problem(list.id(), "The list's button can be at most " + MAX_LIST_BUTTON_LABEL_LENGTH + " characters.");
    }

    // noun: "button" or "choice", as the builder calls them
    private void checkChoices(String nodeId, List<Choice> choices, String noun, int maxTitleLength) {
        Set<String> ids = new HashSet<>();
        Set<String> titles = new HashSet<>();
        for (Choice choice : choices) checkChoice(nodeId, choice, ids, titles, noun, maxTitleLength);
    }

    // WhatsApp refuses two choices with the same title, and a tap couldn't tell two outputs with the same ID apart
    private void checkChoice(String nodeId, Choice choice, Set<String> ids, Set<String> titles, String noun, int maxTitleLength) {
        boolean validId = choice.id() != null && CHOICE_ID.matcher(choice.id()).matches() && !choice.id().equals(Choice.OTHER);
        if (!validId || !ids.add(choice.id())) problem(nodeId, "A " + noun + " is broken. Delete it and add it again.");
        if (choice.description() != null && choice.description().length() > MAX_DESCRIPTION_LENGTH) problem(nodeId, "A " + noun + "'s description can be at most " + MAX_DESCRIPTION_LENGTH + " characters.");
        if (isBlank(choice.title())) {
            problem(nodeId, "Give every " + noun + " a title.");
            return;
        }
        if (choice.title().length() > maxTitleLength) problem(nodeId, "A " + noun + "'s title can be at most " + maxTitleLength + " characters.");
        if (!titles.add(choice.title().strip().toLowerCase(Locale.ROOT))) problem(nodeId, "Two " + noun + "s are called “" + choice.title().strip() + "”. Give each its own title.");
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

    private void checkHandOver(HandOverNode handOver) {
        if (handOver.note().length() > MAX_NOTE_LENGTH) problem(handOver.id(), "A note for your team can be at most " + MAX_NOTE_LENGTH + " characters.");
    }

    private void checkDelay(DelayNode delay) {
        Duration wait = delay.duration();
        if (wait.compareTo(MIN_DELAY) < 0 || wait.compareTo(MAX_DELAY) > 0) problem(delay.id(), "A delay can be from 1 minute to 24 hours.");
    }

    // Only the shape: whether the address leads somewhere public is the engine's check, on every call, since DNS can change
    private void checkWebhook(WebhookNode webhook) {
        checkWebhookAddress(webhook);
        if (webhook.saves().size() > MAX_SAVES) problem(webhook.id(), "A webhook can save at most " + MAX_SAVES + " values from its answer.");
        for (WebhookNode.Save save : webhook.saves()) checkSave(webhook.id(), save);
    }

    private void checkSave(String nodeId, WebhookNode.Save save) {
        if (save.path() == null || !ANSWER_PATH.matcher(save.path().strip()).matches()) problem(nodeId, "Say where the value is in the answer, like order.status or items.0.name.");
        checkVariableName(nodeId, save.variable(), "Name each value you save from the answer.", "A saved value's name uses only letters, digits and _, starts with a letter, and is at most 40 characters.");
    }

    private void checkWebhookAddress(WebhookNode webhook) {
        if (webhook.url().isBlank()) {
            problem(webhook.id(), "Paste the address of your system, like https://example.com/orders.");
            return;
        }
        if (webhook.url().length() > MAX_URL_LENGTH) {
            problem(webhook.id(), "An address can be at most " + MAX_URL_LENGTH + " characters.");
            return;
        }
        URI address = webAddressOrNull(webhook.url().strip());
        if (address == null || address.getHost() == null || address.getUserInfo() != null) {
            problem(webhook.id(), "That isn't a full web address. It looks like https://example.com/orders.");
            return;
        }
        if (!"https".equalsIgnoreCase(address.getScheme())) problem(webhook.id(), "Hatch only calls https:// addresses, so what it sends stays private.");
    }

    private static URI webAddressOrNull(String url) {
        try {
            return URI.create(url);
        } catch (IllegalArgumentException notAnAddress) {
            return null;
        }
    }

    private void checkSetVariable(SetVariableNode set) {
        checkVariableName(set.id(), set.variable(), "Name the value, so later steps can use it.", "A value's name uses only letters, digits and _, starts with a letter, and is at most 40 characters.");
        if (set.value() == null || set.value().isBlank()) {
            problem(set.id(), "Type the value this step keeps.");
            return;
        }
        if (set.value().length() > MAX_VALUE_LENGTH) problem(set.id(), "A value can be at most " + MAX_VALUE_LENGTH + " characters.");
    }

    private void checkParse(ParseNode parse) {
        if (parse.source() == null || parse.source().isBlank()) problem(parse.id(), "Pick the answer this step reads.");
        if (parse.kind() == null) problem(parse.id(), "Choose what this step looks for.");
        checkVariableName(parse.id(), parse.variable(), "Name what it finds, so later steps can use it.", "A found value's name uses only letters, digits and _, starts with a letter, and is at most 40 characters.");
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
            checkPlaceholdersIn(node.id(), textOf(node));
            checkVariableKept(node.id(), variableReadBy(node));
        }
    }

    private void checkVariableKept(String nodeId, String variable) {
        if (variable == null || variable.isBlank()) return;
        if (keptVariables.contains(variable)) return;
        problem(nodeId, "No step keeps a value called " + variable + ".");
    }

    // The kept value a step reads directly, rather than through {{vars.x}} in a text
    private static String variableReadBy(FlowNode node) {
        return switch (node) {
            case ConditionNode condition -> condition.variable();
            case ParseNode parse -> parse.source();
            default -> null;
        };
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

    // The engine sends any {{…}} it can't fill in as typed, so only the customer's details and {{vars.<name>}} pass
    private void checkPlaceholdersIn(String nodeId, String text) {
        if (text == null) return;
        Set<String> unknown = new LinkedHashSet<>();
        Matcher found = PLACEHOLDER.matcher(text);
        while (found.find()) {
            String inside = found.group(1);
            if (CONTACT_FIELDS.contains(inside) || inside.startsWith("vars.")) continue;
            unknown.add(inside);
        }
        for (String inside : unknown) problem(nodeId, unknownPlaceholder(inside));
    }

    private static String unknownPlaceholder(String inside) {
        String typed = "{{" + inside + "}} would go out as typed. ";
        if (VARIABLE_NAME.matcher(inside).matches()) return typed + "To use the kept value, write {{vars." + inside + "}}.";
        return typed + "Hatch fills in {{contact.name}}, {{contact.phone}} and {{vars.<name>}}; use the buttons under the message.";
    }

    private static String textOf(FlowNode node) {
        return switch (node) {
            case TriggerNode trigger -> null;
            case SendMessageNode message -> message.text();
            case SendTemplateNode template -> String.join("\n", template.headerValues()) + "\n" + String.join("\n", template.bodyValues());
            case AskQuestionNode question -> question.text();
            case ButtonsNode buttons -> buttons.text();
            case ListNode list -> list.text();
            case ConditionNode condition -> null;
            case SetVariableNode set -> set.value();
            case ParseNode parse -> null;
            case HandOverNode handOver -> handOver.note();
            case DelayNode delay -> null;
            case WebhookNode webhook -> null;
        };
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

package com.hatch.engine.run;

import com.hatch.events.flow.ConditionNode;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

// Runs a Condition node: compares the run's variable with the node's value and leaves by "yes" or "no". Sends nothing.
// Text is compared like keywords (trimmed, case ignored). The number comparisons read the first number in the answer, so
// "we'll be 4 of us" is 4; an answer with no number leaves by "no" either way.
@Component
class ConditionStep {

    static final String YES = "yes";
    static final String NO = "no";

    // The same shape platform-service accepts as a Condition's number
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?");

    // Returns the output the run leaves by
    String run(ConditionNode node, FlowRun run) {
        String answer = run.getVariables().getOrDefault(node.variable(), "");
        return holds(node, answer) ? YES : NO;
    }

    static boolean holds(ConditionNode node, String answer) {
        if (node.operator() == null) throw new FlowRunFailedException("Condition " + node.id() + " has no comparison");
        String text = TriggerMatcher.normalized(answer);
        String value = node.value() == null ? "" : TriggerMatcher.normalized(node.value());
        return switch (node.operator()) {
            case IS -> text.equals(value);
            case IS_NOT -> !text.equals(value);
            case CONTAINS -> text.contains(value);
            case IS_EMPTY -> text.isEmpty();
            case IS_NOT_EMPTY -> !text.isEmpty();
            case GREATER_THAN -> compare(answer, node) > 0;
            case LESS_THAN -> compare(answer, node) < 0;
        };
    }

    // The answer's first number against the node's value. No number in the answer compares as 0, never true either way.
    private static int compare(String answer, ConditionNode node) {
        Optional<BigDecimal> number = firstNumber(answer);
        if (number.isEmpty()) return 0;
        return number.get().compareTo(valueOf(node));
    }

    private static Optional<BigDecimal> firstNumber(String text) {
        Matcher found = NUMBER.matcher(text);
        if (!found.find()) return Optional.empty();
        return Optional.of(new BigDecimal(found.group()));
    }

    private static BigDecimal valueOf(ConditionNode node) {
        String value = node.value() == null ? "" : node.value().strip();
        if (!NUMBER.matcher(value).matches()) throw new FlowRunFailedException("Condition " + node.id() + " compares with '" + node.value() + "', which isn't a number");
        return new BigDecimal(value);
    }
}

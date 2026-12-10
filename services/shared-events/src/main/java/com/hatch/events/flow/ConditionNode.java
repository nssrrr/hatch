package com.hatch.events.flow;

// Sends the run one way or the other: compares the run's variable with value, and leaves by "yes" or "no". Text is
// compared trimmed and with case ignored, like keywords. GREATER_THAN and LESS_THAN compare the first number in the
// variable with value, which is a number; a variable with no number in it leaves by "no". IS_EMPTY and IS_NOT_EMPTY
// ignore value. Output ports: yes, no.
public record ConditionNode(String id, Position position, String variable, Operator operator, String value) implements FlowNode {

    public enum Operator { IS, IS_NOT, CONTAINS, IS_EMPTY, IS_NOT_EMPTY, GREATER_THAN, LESS_THAN }
}

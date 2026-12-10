package com.hatch.events.flow;

// A word or phrase that starts a flow. Matching ignores case and the spaces around the customer's message.
public record Keyword(String text, Match match) {

    public enum Match { EXACT, CONTAINS }
}

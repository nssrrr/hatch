package com.hatch.events.flow;

// One choice of a Buttons or List step: id names its output, title is what the customer sees and taps, description is
// the line under a list row's title (null on a button). A step with choices leaves by OTHER for anything else.
public record Choice(String id, String title, String description) {

    public static final String OTHER = "other";
}

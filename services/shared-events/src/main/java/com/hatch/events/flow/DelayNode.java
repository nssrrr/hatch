package com.hatch.events.flow;

import java.time.Duration;

// Waits a while before the next step: amount minutes or hours, from 1 minute to 24 hours (platform-service checks). The
// run sleeps on this node and the engine wakes it when the time is up. A message during the wait starts nothing.
public record DelayNode(String id, Position position, int amount, Unit unit) implements FlowNode {

    public enum Unit { MINUTES, HOURS }

    public DelayNode {
        unit = unit == null ? Unit.MINUTES : unit;
    }

    public Duration duration() {
        return unit == Unit.HOURS ? Duration.ofHours(amount) : Duration.ofMinutes(amount);
    }
}

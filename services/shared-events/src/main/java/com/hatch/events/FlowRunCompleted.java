package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// flow.run.completed: a FlowRun of one version of a flow reached its end, including by handing the chat to the team.
// Not sent for a run that failed, was cancelled or expired. For the activity feed's counts (014).
public record FlowRunCompleted(UUID eventId, UUID workspaceId, Instant occurredAt, UUID flowId, int version, UUID runId) {

    public static final String ROUTING_KEY = "flow.run.completed";
}

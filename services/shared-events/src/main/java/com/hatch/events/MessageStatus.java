package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// message.status: where a message we sent is now, from Meta's status webhooks, or FAILED when the connector couldn't send
// it. messageId is the one from message.send. wamid is null when the message never reached Meta. reason is only set for
// FAILED, written for the person who sent the message. at is when it happened, by Meta's clock when Meta says so.
public record MessageStatus(UUID eventId, UUID workspaceId, Instant occurredAt, UUID messageId, String wamid, Status status, String reason, Instant at) {

    public static final String ROUTING_KEY = "message.status";

    public enum Status { SENT, DELIVERED, READ, FAILED }
}

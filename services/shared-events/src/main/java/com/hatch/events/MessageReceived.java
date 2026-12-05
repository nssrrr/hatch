package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// message.received: a customer sent a message to one of the workspace's numbers. wamid is Meta's ID for the message, the
// dedupe key everywhere. sentAt is Meta's timestamp, so order by it, not by arrival. text is null for anything but text.
public record MessageReceived(UUID eventId, UUID workspaceId, Instant occurredAt, String wamid, String phoneNumberId, String contactWaId, String contactName, String type, String text, Instant sentAt) {

    public static final String ROUTING_KEY = "message.received";
}

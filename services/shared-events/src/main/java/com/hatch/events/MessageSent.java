package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// message.sent: Meta accepted a message we asked it to send. messageId is the one from message.send; wamid is Meta's ID
// for it, which its status updates refer to.
public record MessageSent(UUID eventId, UUID workspaceId, Instant occurredAt, UUID messageId, String wamid) {

    public static final String ROUTING_KEY = "message.sent";
}

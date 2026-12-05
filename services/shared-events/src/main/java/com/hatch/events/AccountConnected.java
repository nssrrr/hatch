package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// account.connected: a workspace connected a WhatsApp Business number, or connected it again (say, with a new token)
public record AccountConnected(UUID eventId, UUID workspaceId, Instant occurredAt, String phoneNumberId, String displayNumber, String verifiedName) {

    public static final String ROUTING_KEY = "account.connected";
}

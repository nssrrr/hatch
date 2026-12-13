package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// message.received: a customer sent a message to one of the workspace's numbers. wamid is Meta's ID for the message, the
// dedupe key everywhere. sentAt is Meta's timestamp, so order by it, not by arrival. text is null for anything but text,
// a tapped button (type "interactive", its title) or a tapped template quick reply (type "button", its text). choiceId
// is the tapped choice's ID, as the bot sent it, or a quick reply's payload; null for anything typed.
public record MessageReceived(UUID eventId, UUID workspaceId, Instant occurredAt, String wamid, String phoneNumberId, String contactWaId, String contactName, String type, String text, Instant sentAt, String choiceId) {

    public static final String ROUTING_KEY = "message.received";
}

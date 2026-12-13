package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// conversation.handed_over: a bot handed the chat with contactWaId on phoneNumberId to the business's team, and bots stay
// quiet there until an agent hands it back. flowName is the bot's name as published; note is the step's note for the
// team, filled in, or empty. The engine knows no conversation IDs, so the inbox finds the chat by number and contact.
public record ConversationHandedOver(UUID eventId, UUID workspaceId, Instant occurredAt, String phoneNumberId, String contactWaId, UUID flowId, String flowName, String note) {

    public static final String ROUTING_KEY = "conversation.handed_over";
}

package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// conversation.handed_back: an agent gave the chat with contactWaId on phoneNumberId back to the bots. The customer's next
// message starts a bot as usual. handedBackBy is the agent's name.
public record ConversationHandedBack(UUID eventId, UUID workspaceId, Instant occurredAt, String phoneNumberId, String contactWaId, String handedBackBy) {

    public static final String ROUTING_KEY = "conversation.handed_back";
}

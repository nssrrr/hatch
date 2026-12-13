package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// conversation.taken_over: an agent took the chat with contactWaId on phoneNumberId, with the button or by replying while
// bots had it. Bots stay quiet there, and a run waiting in it is cancelled, until an agent hands it back. takenOverBy is
// the agent's name. The inbox finds the chat by number and contact, the same way the engine does.
public record ConversationTakenOver(UUID eventId, UUID workspaceId, Instant occurredAt, String phoneNumberId, String contactWaId, String takenOverBy) {

    public static final String ROUTING_KEY = "conversation.taken_over";
}

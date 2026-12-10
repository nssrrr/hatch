package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// message.send: please send this message to a customer from one of the workspace's numbers. messageId is the sender's ID
// for the message and the dedupe key: the same messageId is sent at most once. to is the customer's WhatsApp ID.
// type is "text" for now, with text as the body. sender says who wrote it: an agent in the inbox, or a bot (flow-engine).
// The inbox stores bot messages from this event; an agent's reply it already stored itself.
public record MessageSend(UUID eventId, UUID workspaceId, Instant occurredAt, UUID messageId, String phoneNumberId, String to, String type, String text, Sender sender) {

    public static final String ROUTING_KEY = "message.send";

    public enum Sender { AGENT, BOT }
}

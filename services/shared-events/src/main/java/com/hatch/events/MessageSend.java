package com.hatch.events;

import java.time.Instant;
import java.util.UUID;

// message.send: please send this message to a customer from one of the workspace's numbers. messageId is the sender's ID
// for the message and the dedupe key: the same messageId is sent at most once. to is the customer's WhatsApp ID.
// type is "text" for now, with text as the body.
public record MessageSend(UUID eventId, UUID workspaceId, Instant occurredAt, UUID messageId, String phoneNumberId, String to, String type, String text) {

    public static final String ROUTING_KEY = "message.send";
}

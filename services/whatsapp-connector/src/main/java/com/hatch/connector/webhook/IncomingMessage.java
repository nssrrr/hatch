package com.hatch.connector.webhook;

import com.hatch.events.MessageReceived;
import java.time.Instant;
import java.util.UUID;

// One message a customer sent, as read from Meta's webhook, before we know whose it is. choiceId is set for a tap.
record IncomingMessage(String wamid, String phoneNumberId, String contactWaId, String contactName, String type, String text, Instant sentAt, String choiceId) {

    MessageReceived toEvent(UUID workspaceId) {
        return new MessageReceived(UUID.randomUUID(), workspaceId, Instant.now(), wamid, phoneNumberId, contactWaId, contactName, type, text, sentAt, choiceId);
    }
}

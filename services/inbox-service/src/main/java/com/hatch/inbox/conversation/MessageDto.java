package com.hatch.inbox.conversation;

import java.time.Instant;
import java.util.UUID;

// One message as the inbox shows it. text is null for anything but a text message.
// status and sentByName are only set on replies sent from the inbox; failureReason only on a reply that failed.
record MessageDto(UUID id, Message.Direction direction, String type, String text, Instant sentAt, Message.Status status, String failureReason, String sentByName) {

    static MessageDto from(Message message) {
        return new MessageDto(message.getId(), message.getDirection(), message.getType(), message.getText(), message.getSentAt(), message.getStatus(), message.getFailureReason(), message.getSentByName());
    }
}

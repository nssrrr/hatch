package com.hatch.inbox.conversation;

import java.time.Instant;
import java.util.UUID;

// One message as the inbox shows it. text is null for anything but a text message.
// status and sender are set on outgoing messages, sentByName only on an agent's reply, failureReason only on an outgoing
// message that failed.
record MessageDto(UUID id, Message.Direction direction, String type, String text, Instant sentAt, Message.Status status, String failureReason, Message.Sender sender, String sentByName) {

    static MessageDto from(Message message) {
        return new MessageDto(message.getId(), message.getDirection(), message.getType(), message.getText(), message.getSentAt(), message.getStatus(), message.getFailureReason(), message.getSender(), message.getSentByName());
    }
}

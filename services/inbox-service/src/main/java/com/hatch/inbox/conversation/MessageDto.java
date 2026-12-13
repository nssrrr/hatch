package com.hatch.inbox.conversation;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// One message as the inbox shows it. text is null for media and other kinds the inbox doesn't show yet.
// status and sender are set on outgoing messages, sentByName only on an agent's reply, failureReason only on an outgoing
// message that failed, templateName and templateLanguage only on a template, choices only on a bot's interactive message.
record MessageDto(UUID id, Message.Direction direction, String type, String text, Instant sentAt, Message.Status status, String failureReason, Message.Sender sender, String sentByName, String templateName, String templateLanguage, List<String> choices) {

    static MessageDto from(Message message) {
        return new MessageDto(message.getId(), message.getDirection(), message.getType(), message.getText(), message.getSentAt(), message.getStatus(), message.getFailureReason(), message.getSender(), message.getSentByName(), message.getTemplateName(), message.getTemplateLanguage(), message.getChoices());
    }
}

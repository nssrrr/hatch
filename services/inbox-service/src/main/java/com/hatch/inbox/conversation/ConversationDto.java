package com.hatch.inbox.conversation;

import java.util.UUID;

// One row of the inbox list. contactName is null when Meta sent no profile name; the frontend shows the number instead.
record ConversationDto(UUID id, String contactWaId, String contactName, String phoneNumberId, MessageDto lastMessage) {

    static ConversationDto from(Message lastMessage) {
        Conversation conversation = lastMessage.getConversation();
        Contact contact = conversation.getContact();
        return new ConversationDto(conversation.getId(), contact.getWaId(), contact.getName(), conversation.getPhoneNumberId(), MessageDto.from(lastMessage));
    }
}

package com.hatch.inbox.conversation;

import java.time.Instant;
import java.util.UUID;

// One row of the inbox list. contactName is null when Meta sent no profile name; the frontend shows the number instead.
// replyWindowClosesAt is when free-form replies stop being allowed, so the 24-hour rule lives here and not in the browser.
record ConversationDto(UUID id, String contactWaId, String contactName, String phoneNumberId, Instant replyWindowClosesAt, MessageDto lastMessage) {

    static ConversationDto from(Message lastMessage) {
        Conversation conversation = lastMessage.getConversation();
        Contact contact = conversation.getContact();
        return new ConversationDto(conversation.getId(), contact.getWaId(), contact.getName(), conversation.getPhoneNumberId(), conversation.replyWindowClosesAt(), MessageDto.from(lastMessage));
    }
}

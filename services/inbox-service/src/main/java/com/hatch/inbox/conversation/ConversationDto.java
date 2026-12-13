package com.hatch.inbox.conversation;

import java.time.Instant;
import java.util.UUID;

// One row of the inbox list. contactName is null when Meta sent no profile name; the frontend shows the number instead.
// replyWindowClosesAt is when free-form replies stop being allowed, so the 24-hour rule lives here and not in the browser.
// handledBy says whether bots or the team answer. While the team has it, either a bot handed it over (handedOverBy, the
// bot's name, handoverNote and handedOverAt) or an agent took it (takenOverBy and takenOverAt). All null while bots have it.
record ConversationDto(UUID id, String contactWaId, String contactName, String phoneNumberId, Instant replyWindowClosesAt, MessageDto lastMessage, Conversation.HandledBy handledBy, String handedOverBy, String handoverNote, Instant handedOverAt, String takenOverBy, Instant takenOverAt) {

    static ConversationDto from(Message lastMessage) {
        Conversation conversation = lastMessage.getConversation();
        Contact contact = conversation.getContact();
        return new ConversationDto(conversation.getId(), contact.getWaId(), contact.getName(), conversation.getPhoneNumberId(), conversation.replyWindowClosesAt(), MessageDto.from(lastMessage), conversation.getHandledBy(), conversation.getHandedOverByFlow(), conversation.getHandoverNote(), conversation.getHandedOverAt(), conversation.getTakenOverBy(), conversation.getTakenOverAt());
    }
}

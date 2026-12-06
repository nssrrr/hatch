package com.hatch.inbox.conversation;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Reads the inbox for the request's workspace. Every query is filtered by @TenantId.
// The whole list and whole history for now; paging comes when inboxes get long.
@Service
@Transactional(readOnly = true)
class ConversationService {

    private final ConversationRepository conversations;
    private final MessageRepository messages;

    ConversationService(ConversationRepository conversations, MessageRepository messages) {
        this.conversations = conversations;
        this.messages = messages;
    }

    List<ConversationDto> list() {
        return messages.findLastMessageOfEachConversation().stream().map(ConversationDto::from).toList();
    }

    List<MessageDto> messagesOf(UUID conversationId) {
        if (!conversations.existsById(conversationId)) throw new ConversationNotFoundException(conversationId);
        return messages.findHistoryOf(conversationId).stream().map(MessageDto::from).toList();
    }
}

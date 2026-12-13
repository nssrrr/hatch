package com.hatch.inbox.conversation;

import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Reads the inbox for the request's workspace. Every query is filtered by @TenantId.
// The whole list for now; a chat's history comes a page at a time, newest page first (016).
@Service
@Transactional(readOnly = true)
class ConversationService {

    static final int MAX_PAGE_SIZE = 100;

    private final ConversationRepository conversations;
    private final MessageRepository messages;

    ConversationService(ConversationRepository conversations, MessageRepository messages) {
        this.conversations = conversations;
        this.messages = messages;
    }

    List<ConversationDto> list() {
        return messages.findLastMessageOfEachConversation().stream().map(ConversationDto::from).toList();
    }

    // Up to `limit` messages, oldest first: the newest ones, or the ones just before the message `before`.
    // A page shorter than the limit means there's nothing older.
    List<MessageDto> messagesOf(UUID conversationId, UUID before, int limit) {
        if (limit < 1 || limit > MAX_PAGE_SIZE) throw new InvalidPageException("A page holds 1 to " + MAX_PAGE_SIZE + " messages, not " + limit + ".");
        if (!conversations.existsById(conversationId)) throw new ConversationNotFoundException(conversationId);
        List<Message> newestFirst = pageOf(conversationId, before, Limit.of(limit));
        return newestFirst.reversed().stream().map(MessageDto::from).toList();
    }

    private List<Message> pageOf(UUID conversationId, UUID before, Limit limit) {
        if (before == null) return messages.findNewestOf(conversationId, limit);
        if (!messages.existsByIdAndConversationId(before, conversationId)) throw new MessageNotFoundException(before, conversationId);
        return messages.findOlderThan(conversationId, before, limit);
    }
}

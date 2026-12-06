package com.hatch.inbox.conversation;

import java.util.UUID;

// Also what another workspace's conversation looks like: @TenantId hides it, so it simply isn't found
public class ConversationNotFoundException extends RuntimeException {

    ConversationNotFoundException(UUID conversationId) {
        super("No conversation " + conversationId + " in this workspace");
    }
}

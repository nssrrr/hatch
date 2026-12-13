package com.hatch.inbox.conversation;

import java.util.UUID;

// A page asked for the messages before one that isn't in this chat, or in this workspace
public class MessageNotFoundException extends RuntimeException {

    MessageNotFoundException(UUID messageId, UUID conversationId) {
        super("No message " + messageId + " in conversation " + conversationId);
    }
}

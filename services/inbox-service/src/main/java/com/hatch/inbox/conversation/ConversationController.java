package com.hatch.inbox.conversation;

import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// The workspace comes from X-Workspace-Id, which the gateway checks against the user's memberships
@RestController
@RequestMapping("/api/inbox/conversations")
class ConversationController {

    private final ConversationService conversations;

    ConversationController(ConversationService conversations) {
        this.conversations = conversations;
    }

    @GetMapping
    List<ConversationDto> list() {
        return conversations.list();
    }

    @GetMapping("/{conversationId}/messages")
    List<MessageDto> messages(@PathVariable UUID conversationId) {
        return conversations.messagesOf(conversationId);
    }
}

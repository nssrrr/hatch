package com.hatch.inbox.conversation;

import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// The workspace comes from X-Workspace-Id, which the gateway checks against the user's memberships
@RestController
@RequestMapping("/api/inbox/conversations")
class ConversationController {

    private final ConversationService conversations;
    private final ReplyService replies;

    ConversationController(ConversationService conversations, ReplyService replies) {
        this.conversations = conversations;
        this.replies = replies;
    }

    @GetMapping
    List<ConversationDto> list() {
        return conversations.list();
    }

    @GetMapping("/{conversationId}/messages")
    List<MessageDto> messages(@PathVariable UUID conversationId) {
        return conversations.messagesOf(conversationId);
    }

    // 201 also for a retry of a reply that's already stored: it's the same message either way
    @PostMapping("/{conversationId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    MessageDto reply(@PathVariable UUID conversationId, @RequestBody ReplyRequest reply, @AuthenticationPrincipal Jwt token) {
        return replies.send(conversationId, reply, Agent.from(token));
    }
}

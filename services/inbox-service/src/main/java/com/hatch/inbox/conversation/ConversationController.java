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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// The workspace comes from X-Workspace-Id, which the gateway checks against the user's memberships
@RestController
@RequestMapping("/api/inbox/conversations")
class ConversationController {

    private final ConversationService conversations;
    private final ReplyService replies;
    private final TemplateSendService templates;
    private final TeamChats teamChats;

    ConversationController(ConversationService conversations, ReplyService replies, TemplateSendService templates, TeamChats teamChats) {
        this.conversations = conversations;
        this.replies = replies;
        this.templates = templates;
        this.teamChats = teamChats;
    }

    @GetMapping
    List<ConversationDto> list() {
        return conversations.list();
    }

    // The newest page, or with `before` the page just older than that message
    @GetMapping("/{conversationId}/messages")
    List<MessageDto> messages(@PathVariable UUID conversationId, @RequestParam(required = false) UUID before, @RequestParam(defaultValue = "50") int limit) {
        return conversations.messagesOf(conversationId, before, limit);
    }

    // 201 also for a retry of a reply that's already stored: it's the same message either way
    @PostMapping("/{conversationId}/messages")
    @ResponseStatus(HttpStatus.CREATED)
    MessageDto reply(@PathVariable UUID conversationId, @RequestBody ReplyRequest reply, @AuthenticationPrincipal Jwt token) {
        return replies.send(conversationId, reply, Agent.from(token));
    }

    // Never 409: a template is the one thing an agent can send once the 24-hour window has closed
    @PostMapping("/{conversationId}/templates")
    @ResponseStatus(HttpStatus.CREATED)
    MessageDto sendTemplate(@PathVariable UUID conversationId, @RequestBody TemplateSendRequest request, @AuthenticationPrincipal Jwt token) {
        return templates.send(conversationId, request, Agent.from(token));
    }

    // 204 either way: the inbox reloads the conversation when the socket says it changed
    @PostMapping("/{conversationId}/take-over")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void takeOver(@PathVariable UUID conversationId, @AuthenticationPrincipal Jwt token) {
        teamChats.takeOver(conversationId, Agent.from(token));
    }

    @PostMapping("/{conversationId}/hand-back")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void handBack(@PathVariable UUID conversationId, @AuthenticationPrincipal Jwt token) {
        teamChats.handBack(conversationId, Agent.from(token));
    }
}

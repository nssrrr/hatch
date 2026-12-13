package com.hatch.engine.pause;

import java.time.Instant;
import org.springframework.stereotype.Service;

// The chats where bots stay quiet because the business's team has them (decisions.md, 2026-12-11). The engine keeps its
// own record, fed by its own Hand over steps and the inbox's events, since it decides on every message and can't read the
// inbox's data.
@Service
public class PausedConversations {

    private final PausedConversationRepository conversations;

    PausedConversations(PausedConversationRepository conversations) {
        this.conversations = conversations;
    }

    // Must run inside WorkspaceScope and the caller's transaction. Returns false when the chat already has this change or
    // a newer one.
    public boolean pause(String phoneNumberId, String contactWaId, Instant at) {
        return change(phoneNumberId, contactWaId, true, at);
    }

    // Must run inside WorkspaceScope and the caller's transaction. A hand back that overtakes its takeover is still kept,
    // so the takeover arriving after it changes nothing.
    public boolean unpause(String phoneNumberId, String contactWaId, Instant at) {
        return change(phoneNumberId, contactWaId, false, at);
    }

    private boolean change(String phoneNumberId, String contactWaId, boolean paused, Instant at) {
        PausedConversation conversation = conversations.findByPhoneNumberIdAndContactWaId(phoneNumberId, contactWaId).orElseGet(() -> PausedConversation.of(phoneNumberId, contactWaId));
        if (!conversation.change(paused, at)) return false;
        conversations.save(conversation);
        return true;
    }

    // Must run inside WorkspaceScope
    public boolean isPaused(String phoneNumberId, String contactWaId) {
        return conversations.findByPhoneNumberIdAndContactWaId(phoneNumberId, contactWaId).map(PausedConversation::isPaused).orElse(false);
    }
}

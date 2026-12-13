package com.hatch.engine.pause;

import com.hatch.engine.run.WaitingRuns;
import com.hatch.events.ConversationHandedBack;
import com.hatch.events.ConversationTakenOver;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// What the inbox's agents do to a chat, as the engine hears it: taking it pauses the bots and cancels a run waiting there,
// handing it back lets the bots answer again
@Service
class TeamChats {

    private static final Logger log = LoggerFactory.getLogger(TeamChats.class);

    private final PausedConversations pausedConversations;
    private final WaitingRuns waitingRuns;

    TeamChats(PausedConversations pausedConversations, WaitingRuns waitingRuns) {
        this.pausedConversations = pausedConversations;
        this.waitingRuns = waitingRuns;
    }

    // Must run inside WorkspaceScope for the event's workspace. Idempotent: a takeover the chat already has, or one older
    // than its last change, cancels nothing, since a run waiting now may have started after a later hand back.
    @Transactional
    void takenOver(ConversationTakenOver event) {
        if (!pausedConversations.pause(event.phoneNumberId(), event.contactWaId(), event.occurredAt())) {
            log.info("Skipped takeover {}: the chat has this change or a newer one", event.eventId());
            return;
        }
        waitingRuns.cancelFor(event.phoneNumberId(), event.contactWaId());
        log.info("Bots are quiet in the chat with {} on {}: {} took it", event.contactWaId(), event.phoneNumberId(), event.takenOverBy());
    }

    // Must run inside WorkspaceScope for the event's workspace. Idempotent like takenOver.
    @Transactional
    void handedBack(ConversationHandedBack event) {
        if (!pausedConversations.unpause(event.phoneNumberId(), event.contactWaId(), event.occurredAt())) {
            log.info("Skipped hand back {}: the chat has this change or a newer one", event.eventId());
            return;
        }
        log.info("Bots answer the chat with {} on {} again: {} handed it back", event.contactWaId(), event.phoneNumberId(), event.handedBackBy());
    }
}

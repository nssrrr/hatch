package com.hatch.engine.run;

import com.hatch.engine.pause.PausedConversations;
import com.hatch.engine.flow.PublishedFlow;
import com.hatch.engine.flow.LiveFlows;
import com.hatch.events.MessageReceived;
import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Decides what a customer's message does: answer the question a run waits on, start the flow whose keyword it matches,
// or nothing (also while the team has the chat, or a run is in a delay). A message that starts nothing is still in the inbox.
@Service
class IncomingMessages {

    private static final Logger log = LoggerFactory.getLogger(IncomingMessages.class);

    // A question older than WhatsApp's reply window counts as abandoned: the next message is a new one
    static final Duration REPLY_WINDOW = Duration.ofHours(24);

    // What a customer typed, a quick reply they tapped under a template, or a button or list choice they tapped: a bot
    // reads all three by their text, and a waiting step also by the tap's choice
    private static final Set<String> READABLE_TYPES = Set.of("text", "button", "interactive");

    private final ProcessedMessages processed;
    private final FlowRunRepository runs;
    private final LiveFlows liveFlows;
    private final FlowRunner runner;
    private final PausedConversations pausedConversations;

    IncomingMessages(ProcessedMessages processed, FlowRunRepository runs, LiveFlows liveFlows, FlowRunner runner, PausedConversations pausedConversations) {
        this.processed = processed;
        this.runs = runs;
        this.liveFlows = liveFlows;
        this.runner = runner;
        this.pausedConversations = pausedConversations;
    }

    // Must run inside WorkspaceScope for the event's workspace. Idempotent by wamid: the dedupe row, the run and its
    // message.send all belong to one transaction, and a send that went out before a rollback is sent again with the same
    // message ID, which the connector skips.
    @Transactional
    void handle(MessageReceived message) {
        if (!READABLE_TYPES.contains(message.type())) return;
        if (!processed.markProcessed(message.wamid())) {
            log.info("Skipped message {}: already handled", message.wamid());
            return;
        }
        if (pausedConversations.isPaused(message.phoneNumberId(), message.contactWaId())) {
            log.info("Message {} starts no flow: the team has this chat", message.wamid());
            return;
        }
        Optional<FlowRun> waiting = waitingRun(message);
        if (waiting.isPresent() && waiting.get().isAsleep()) {
            log.info("Message {} starts no flow: run {} is in a delay until {}", message.wamid(), waiting.get().getId(), waiting.get().getWakeAt());
            return;
        }
        if (waiting.isPresent()) {
            runner.resume(waiting.get(), message);
            return;
        }
        Optional<PublishedFlow> flow = TriggerMatcher.match(message.text(), liveFlows.inCurrentWorkspace());
        if (flow.isEmpty()) {
            log.info("Message {} starts no flow in workspace {}", message.wamid(), message.workspaceId());
            return;
        }
        runner.start(flow.get(), message);
    }

    // Flushed after expiring, so the expired run leaves the one-active-run index before a new run is inserted
    private Optional<FlowRun> waitingRun(MessageReceived message) {
        Optional<FlowRun> waiting = runs.findByPhoneNumberIdAndContactWaIdAndStatus(message.phoneNumberId(), message.contactWaId(), FlowRun.Status.WAITING);
        if (waiting.isEmpty() || !waiting.get().hasWaitedLongerThan(REPLY_WINDOW)) return waiting;
        waiting.get().expired();
        runs.flush();
        log.info("Run {} expired: it waited more than {} for an answer", waiting.get().getId(), REPLY_WINDOW);
        return Optional.empty();
    }
}

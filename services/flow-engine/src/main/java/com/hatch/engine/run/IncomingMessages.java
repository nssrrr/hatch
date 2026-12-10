package com.hatch.engine.run;

import com.hatch.engine.flow.LiveFlow;
import com.hatch.engine.flow.LiveFlows;
import com.hatch.events.MessageReceived;
import java.time.Duration;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Decides what a customer's message does: answer the question a run waits on, start the flow whose keyword it matches,
// or nothing. A message that starts nothing is still in the inbox.
@Service
class IncomingMessages {

    private static final Logger log = LoggerFactory.getLogger(IncomingMessages.class);

    // A question older than WhatsApp's reply window counts as abandoned: the next message is a new one
    static final Duration REPLY_WINDOW = Duration.ofHours(24);

    private final ProcessedMessages processed;
    private final FlowRunRepository runs;
    private final LiveFlows liveFlows;
    private final FlowRunner runner;

    IncomingMessages(ProcessedMessages processed, FlowRunRepository runs, LiveFlows liveFlows, FlowRunner runner) {
        this.processed = processed;
        this.runs = runs;
        this.liveFlows = liveFlows;
        this.runner = runner;
    }

    // Must run inside WorkspaceScope for the event's workspace. Idempotent by wamid: the dedupe row, the run and its
    // message.send all belong to one transaction, and a send that went out before a rollback is sent again with the same
    // message ID, which the connector skips.
    @Transactional
    void handle(MessageReceived message) {
        if (!"text".equals(message.type())) return;
        if (!processed.markProcessed(message.wamid())) {
            log.info("Skipped message {}: already handled", message.wamid());
            return;
        }
        Optional<FlowRun> waiting = waitingRun(message);
        if (waiting.isPresent()) {
            runner.resume(waiting.get(), message);
            return;
        }
        Optional<LiveFlow> flow = TriggerMatcher.match(message.text(), liveFlows.inCurrentWorkspace());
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

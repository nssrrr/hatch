package com.hatch.engine.run;

import com.hatch.engine.flow.LiveFlow;
import com.hatch.engine.flow.LiveFlows;
import com.hatch.events.MessageReceived;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Decides what a customer's message does: start the flow whose keyword it matches, or nothing. A message that starts
// nothing is still in the inbox.
@Service
class IncomingMessages {

    private static final Logger log = LoggerFactory.getLogger(IncomingMessages.class);

    private final ProcessedMessages processed;
    private final LiveFlows liveFlows;
    private final FlowRunner runner;

    IncomingMessages(ProcessedMessages processed, LiveFlows liveFlows, FlowRunner runner) {
        this.processed = processed;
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
        Optional<LiveFlow> flow = TriggerMatcher.match(message.text(), liveFlows.inCurrentWorkspace());
        if (flow.isEmpty()) {
            log.info("Message {} starts no flow in workspace {}", message.wamid(), message.workspaceId());
            return;
        }
        runner.start(flow.get(), message);
    }
}

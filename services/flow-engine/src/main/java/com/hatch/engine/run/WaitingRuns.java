package com.hatch.engine.run;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

// Runs waiting for a customer's answer or asleep on a Delay, as the rest of the engine sees them: turning a bot off
// or the team taking the chat ends them, so no bot answers the customer's next reply or wakes later (decisions.md,
// 2026-12-10).
@Service
public class WaitingRuns {

    private static final Logger log = LoggerFactory.getLogger(WaitingRuns.class);

    private final FlowRunRepository runs;

    WaitingRuns(FlowRunRepository runs) {
        this.runs = runs;
    }

    // Must run inside WorkspaceScope and the caller's transaction. When an agent takes the chat, the bot must not answer
    // a question it asked before: after a hand back, the next message starts a bot afresh.
    public void cancelFor(String phoneNumberId, String contactWaId) {
        Optional<FlowRun> waiting = runs.findByPhoneNumberIdAndContactWaIdAndStatus(phoneNumberId, contactWaId, FlowRun.Status.WAITING);
        if (waiting.isEmpty()) return;
        waiting.get().cancelled();
        log.info("Cancelled run {}: the team took the chat", waiting.get().getId());
    }

    // Must run inside WorkspaceScope and the caller's transaction. Covers the version turned off and every older one, as
    // turning off does. Runs on a newer version keep waiting.
    public void cancelAll(UUID flowId, int upToVersion) {
        List<FlowRun> waiting = runs.findAllByFlowIdAndVersionLessThanEqualAndStatus(flowId, upToVersion, FlowRun.Status.WAITING);
        for (FlowRun run : waiting) run.cancelled();
        log.info("Cancelled {} waiting runs of flow {} up to version {}", waiting.size(), flowId, upToVersion);
    }
}

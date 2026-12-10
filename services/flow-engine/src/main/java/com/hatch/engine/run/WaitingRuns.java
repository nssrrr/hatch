package com.hatch.engine.run;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

// Runs waiting for a customer's answer, as the rest of the engine sees them: turning a bot off ends them, so the
// customer's next reply gets no bot answer (decisions.md, 2026-12-10).
@Service
public class WaitingRuns {

    private static final Logger log = LoggerFactory.getLogger(WaitingRuns.class);

    private final FlowRunRepository runs;

    WaitingRuns(FlowRunRepository runs) {
        this.runs = runs;
    }

    // Must run inside WorkspaceScope and the caller's transaction. Covers the version turned off and every older one, as
    // turning off does. Runs on a newer version keep waiting.
    public void cancelAll(UUID flowId, int upToVersion) {
        List<FlowRun> waiting = runs.findAllByFlowIdAndVersionLessThanEqualAndStatus(flowId, upToVersion, FlowRun.Status.WAITING);
        for (FlowRun run : waiting) run.cancelled();
        log.info("Cancelled {} waiting runs of flow {} up to version {}", waiting.size(), flowId, upToVersion);
    }
}

package com.hatch.engine.run;

import com.hatch.events.flow.DelayNode;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

// Runs a Delay node: the run sleeps on it, and DueRuns wakes it once the time is up. Sends nothing.
@Component
class DelayStep {

    private static final Logger log = LoggerFactory.getLogger(DelayStep.class);

    String run(DelayNode node, FlowRun run) {
        Instant wakeAt = Instant.now().plus(node.duration());
        run.sleepUntil(node.id(), wakeAt);
        log.info("Run {} sleeps on step {} until {}", run.getId(), node.id(), wakeAt);
        return FlowRunner.NEXT;
    }
}

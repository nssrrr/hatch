package com.hatch.engine.flow;

import com.hatch.engine.run.WaitingRuns;
import com.hatch.events.FlowPublished;
import com.hatch.events.FlowUnpublished;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

// Keeps the engine's copy of every published version, and which version of each flow is live. The two events come on
// separate queues, late or twice, so:
// - a version is stored once (flow ID and version are the dedupe key);
// - a version older than one already stored is kept but never made live;
// - turning off waits for the version it names, then covers it and every older one, and cancels their waiting runs.
// Every method must run inside WorkspaceScope for the event's workspace.
@Service
class FlowVersionService {

    private static final Logger log = LoggerFactory.getLogger(FlowVersionService.class);

    private final FlowVersionRepository versions;
    private final JsonMapper jsonMapper;
    private final WaitingRuns waitingRuns;

    FlowVersionService(FlowVersionRepository versions, JsonMapper jsonMapper, WaitingRuns waitingRuns) {
        this.versions = versions;
        this.jsonMapper = jsonMapper;
        this.waitingRuns = waitingRuns;
    }

    @Transactional
    void store(FlowPublished event) {
        if (versions.existsByFlowIdAndVersion(event.flowId(), event.version())) {
            log.info("Skipped flow {} version {}: already stored", event.flowId(), event.version());
            return;
        }
        List<FlowVersion> stored = versions.findAllByFlowId(event.flowId());
        boolean newest = isNewerThanAll(event.version(), stored);
        if (newest) turnOffAll(stored);
        versions.save(FlowVersion.published(event, jsonMapper.writeValueAsString(event.definition()), newest));
        log.info("Stored flow {} version {} in workspace {}, live: {}", event.flowId(), event.version(), event.workspaceId(), newest);
    }

    // flow.unpublished can overtake its flow.published, since they travel on separate queues. Throwing lets the listener's
    // retry find the version a second later; if it never comes, the event goes to the dead-letter queue.
    @Transactional
    void turnOff(FlowUnpublished event) {
        if (!versions.existsByFlowIdAndVersion(event.flowId(), event.version())) throw new IllegalStateException("Can't turn off flow " + event.flowId() + " version " + event.version() + " in workspace " + event.workspaceId() + ": that version isn't stored yet");
        turnOffAll(versions.findAllByFlowIdAndVersionLessThanEqual(event.flowId(), event.version()));
        waitingRuns.cancelAll(event.flowId(), event.version());
        log.info("Turned off flow {} up to version {} in workspace {}", event.flowId(), event.version(), event.workspaceId());
    }

    private static boolean isNewerThanAll(int version, List<FlowVersion> stored) {
        for (FlowVersion other : stored) {
            if (other.getVersion() > version) return false;
        }
        return true;
    }

    private static void turnOffAll(List<FlowVersion> stored) {
        for (FlowVersion version : stored) version.turnOff();
    }
}

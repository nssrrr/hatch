package com.hatch.platform.flow;

import com.hatch.events.FlowPublished;
import com.hatch.events.FlowUnpublished;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.TriggerNode;
import com.hatch.platform.activity.ActivityService;
import com.hatch.platform.progress.Badge;
import com.hatch.platform.progress.ProgressService;
import com.hatch.platform.messaging.MessagingConfig;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

// Turning a bot on and off. Publishing checks the draft, copies it into a new version that never changes, and announces
// it with flow.published; the engine runs whatever it was last told is live. Every call runs in the current workspace.
// Each event goes out just before the transaction commits, as the inbox does with replies: if it can't be sent, nothing
// is saved and the request fails. Both also go on the workspace's activity feed, in the same transaction.
@Service
public class PublishService {

    private static final Logger log = LoggerFactory.getLogger(PublishService.class);

    private final FlowRepository flows;
    private final FlowVersionRepository versions;
    private final JsonMapper jsonMapper;
    private final RabbitTemplate events;
    private final ActivityService activity;
    private final ProgressService progress;
    private final Clock clock;

    PublishService(FlowRepository flows, FlowVersionRepository versions, JsonMapper jsonMapper, RabbitTemplate events, ActivityService activity, ProgressService progress) {
        this.flows = flows;
        this.versions = versions;
        this.jsonMapper = jsonMapper;
        this.events = events;
        this.activity = activity;
        this.progress = progress;
        this.clock = Clock.systemUTC();
    }

    // publishedBy is the Keycloak user ID of whoever pressed Publish
    @Transactional
    public PublishedDto publish(UUID flowId, String publishedBy) {
        Flow flow = find(flowId);
        FlowDefinition definition = readDefinition(flow.getDefinition());
        List<FlowProblem> problems = FlowChecker.check(definition, keywordsOfOtherLiveBots(flowId));
        if (!problems.isEmpty()) throw new FlowProblemsException(flowId, problems);
        int version = nextVersion(flowId);
        Instant now = clock.instant();
        versions.save(FlowVersion.of(flow, version, now, publishedBy));
        flow.wentLive(version);
        activity.flowPublished(flowId, version, publishedBy, now);
        if (version == 1) progress.award(Badge.FIRST_BOT_LIVE, now);
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, FlowPublished.ROUTING_KEY, new FlowPublished(UUID.randomUUID(), flow.getWorkspaceId(), now, flowId, version, flow.getName(), definition));
        log.info("Published flow {} as version {}", flowId, version);
        return new PublishedDto(version);
    }

    // Turning off a bot that's already off does nothing. turnedOffBy is the Keycloak user ID of whoever pressed Turn off.
    @Transactional
    public void unpublish(UUID flowId, String turnedOffBy) {
        Flow flow = find(flowId);
        Integer liveVersion = flow.getLiveVersion();
        if (liveVersion == null) return;
        Instant now = clock.instant();
        flow.turnedOff();
        activity.flowTurnedOff(flowId, liveVersion, turnedOffBy, now);
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, FlowUnpublished.ROUTING_KEY, new FlowUnpublished(UUID.randomUUID(), flow.getWorkspaceId(), now, flowId, liveVersion));
        log.info("Turned off flow {}, which was live as version {}", flowId, liveVersion);
    }

    private Flow find(UUID flowId) {
        return flows.findById(flowId).orElseThrow(() -> new FlowNotFoundException(flowId));
    }

    private int nextVersion(UUID flowId) {
        return versions.findTopByFlowIdOrderByVersionDesc(flowId).map(latest -> latest.getVersion() + 1).orElse(1);
    }

    // One keyword starts one bot, so a customer's "hi" never has two answers
    private Map<String, String> keywordsOfOtherLiveBots(UUID flowId) {
        Map<String, String> keywords = new HashMap<>();
        for (LiveFlow live : versions.findLiveFlowsOtherThan(flowId)) addKeywords(keywords, live);
        return keywords;
    }

    private void addKeywords(Map<String, String> keywords, LiveFlow live) {
        TriggerNode trigger = triggerOf(readDefinition(live.definition()), live.flowId());
        for (Keyword keyword : trigger.keywords()) keywords.put(FlowChecker.normalized(keyword.text()), live.name());
    }

    // A live version passed the checks, so it has exactly one trigger
    private static TriggerNode triggerOf(FlowDefinition definition, UUID flowId) {
        for (FlowNode node : definition.nodes()) {
            if (node instanceof TriggerNode trigger) return trigger;
        }
        throw new IllegalStateException("The live version of flow " + flowId + " has no trigger");
    }

    private FlowDefinition readDefinition(String definition) {
        return jsonMapper.readValue(definition, FlowDefinition.class);
    }
}

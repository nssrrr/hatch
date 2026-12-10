package com.hatch.platform.flow;

import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.Position;
import com.hatch.events.flow.TriggerNode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

// Flows as the business designs them. Every call runs in the current workspace (@TenantId on Flow).
// The draft is only checked for shape here; whether it can run is checked when it's published (PublishService).
@Service
public class FlowService {

    static final int MAX_NAME_LENGTH = 100;
    static final String TRIGGER_ID = "trigger";

    private final FlowRepository flows;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    FlowService(FlowRepository flows, JsonMapper jsonMapper) {
        this.flows = flows;
        this.jsonMapper = jsonMapper;
        this.clock = Clock.systemUTC();
    }

    @Transactional(readOnly = true)
    public List<FlowSummaryDto> list() {
        List<FlowSummaryDto> summaries = new ArrayList<>();
        for (Flow flow : flows.findAllByOrderByUpdatedAtDesc()) summaries.add(FlowSummaryDto.from(flow));
        return summaries;
    }

    @Transactional
    public FlowDto hatch(NewFlowRequest request) {
        String name = checkedName(request.name());
        FlowDefinition definition = startingDefinition();
        Flow flow = flows.save(Flow.hatch(name, toJson(definition), clock.instant()));
        return FlowDto.from(flow, definition);
    }

    @Transactional(readOnly = true)
    public FlowDto get(UUID flowId) {
        Flow flow = find(flowId);
        return FlowDto.from(flow, fromJson(flow.getDefinition()));
    }

    @Transactional
    public FlowDto saveDraft(UUID flowId, SaveFlowRequest request) {
        String name = checkedName(request.name());
        FlowDefinition definition = checkedShape(request.definition());
        Flow flow = find(flowId);
        Instant now = clock.instant();
        flow.saveDraft(name, toJson(definition), now);
        return FlowDto.from(flow, definition);
    }

    private Flow find(UUID flowId) {
        return flows.findById(flowId).orElseThrow(() -> new FlowNotFoundException(flowId));
    }

    // Every bot starts from a trigger, so a new flow opens with one already on the canvas
    private static FlowDefinition startingDefinition() {
        TriggerNode trigger = new TriggerNode(TRIGGER_ID, new Position(80, 160), List.of());
        return new FlowDefinition(List.of(trigger), List.of());
    }

    private static String checkedName(String name) {
        if (name == null || name.isBlank()) throw new InvalidFlowException("Give your bot a name.");
        String trimmed = name.strip();
        if (trimmed.length() > MAX_NAME_LENGTH) throw new InvalidFlowException("A bot's name can be at most " + MAX_NAME_LENGTH + " characters.");
        return trimmed;
    }

    private static FlowDefinition checkedShape(FlowDefinition definition) {
        if (definition == null) throw new InvalidFlowException("The flow came without its steps.");
        if (definition.nodes() == null || definition.edges() == null) throw new InvalidFlowException("The flow needs its list of steps and its list of lines, even when they're empty.");
        if (definition.nodes().contains(null) || definition.edges().contains(null)) throw new InvalidFlowException("The flow has an empty step or line.");
        for (FlowNode node : definition.nodes()) {
            if (node instanceof TriggerNode trigger) checkKeywords(trigger);
        }
        return definition;
    }

    // The builder never sends a keyword without text; a blank one is fine in a draft and refused at publish. A null one
    // would pass publishing and break whatever reads the keywords afterwards (009, Bugs fixed).
    private static void checkKeywords(TriggerNode trigger) {
        if (trigger.keywords() == null) return;
        for (Keyword keyword : trigger.keywords()) {
            if (keyword == null || keyword.text() == null) throw new InvalidFlowException("The trigger has a keyword with no text.");
        }
    }

    private String toJson(FlowDefinition definition) {
        return jsonMapper.writeValueAsString(definition);
    }

    private FlowDefinition fromJson(String definition) {
        return jsonMapper.readValue(definition, FlowDefinition.class);
    }
}

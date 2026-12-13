package com.hatch.engine.run;

import com.hatch.engine.flow.PublishedFlow;
import com.hatch.engine.secret.WebhookSecrets;
import com.hatch.events.MessageReceived;
import com.hatch.events.flow.WebhookNode;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

// Runs a Webhook node: the run sleeps on it with a deadline, and the call goes out once this transaction commits
// (WebhookCalls), never inside it, so a slow system holds up neither the database nor anyone else's bots. The call's
// answer wakes the run by worked or didntWork; if it never comes, DueRuns wakes it by didntWork at the deadline.
@Component
class WebhookStep {

    // The call's own limit, plus room for the queue and for carrying on afterwards
    static final Duration DEADLINE = WebhookCalls.ANSWER_TIMEOUT.plusSeconds(5);

    private static final Logger log = LoggerFactory.getLogger(WebhookStep.class);

    private final ApplicationEventPublisher events;
    private final JsonMapper jsonMapper;
    private final WebhookSecrets secrets;

    WebhookStep(ApplicationEventPublisher events, JsonMapper jsonMapper, WebhookSecrets secrets) {
        this.events = events;
        this.jsonMapper = jsonMapper;
        this.secrets = secrets;
    }

    // The run sleeps here, so the port returned is never followed: the call's answer, or the deadline, picks the way on
    String run(WebhookNode node, FlowRun run, PublishedFlow flow, MessageReceived message) {
        // To the millisecond: Postgres keeps microseconds, and the call's answer finds the run by this exact time
        Instant deadline = Instant.now().plus(DEADLINE).truncatedTo(ChronoUnit.MILLIS);
        String body = jsonMapper.writeValueAsString(WebhookRequest.of(flow, run, node, message));
        run.sleepUntil(node.id(), deadline);
        events.publishEvent(new WebhookCallDue(message.workspaceId(), run.getId(), node.id(), deadline, node.url(), body, secrets.signatureOf(body), node.saves()));
        log.info("Run {} sleeps on webhook step {} until it answers, or until {}", run.getId(), node.id(), deadline);
        return WebhookNode.WORKED;
    }
}

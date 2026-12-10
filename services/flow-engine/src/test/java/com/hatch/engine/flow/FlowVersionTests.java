package com.hatch.engine.flow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.hatch.engine.TestcontainersConfiguration;
import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.events.FlowPublished;
import com.hatch.events.FlowUnpublished;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.Position;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.TriggerNode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// Events go in through RabbitMQ, as platform-service sends them; the checks read the table directly (JdbcTemplate isn't
// filtered by workspace). Each test uses its own flow, so tests never see each other's versions.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class FlowVersionTests {

    private static final Duration PATIENCE = Duration.ofSeconds(10);
    private static final UUID WORKSPACE = UUID.randomUUID();

    private final RabbitTemplate rabbit;
    private final JdbcTemplate jdbc;

    FlowVersionTests(@Autowired RabbitTemplate rabbit, @Autowired JdbcTemplate jdbc) {
        this.rabbit = rabbit;
        this.jdbc = jdbc;
    }

    @Test
    void storesAPublishedVersionAsLive() {
        UUID flowId = UUID.randomUUID();
        publishAndWait(published(flowId, 1));
        assertThat(isLive(flowId, 1)).isTrue();
        assertThat(jdbc.queryForObject("SELECT workspace_id FROM flow_versions WHERE flow_id = ?", UUID.class, flowId)).isEqualTo(WORKSPACE);
    }

    @Test
    void storesTheWholeDefinition() {
        UUID flowId = UUID.randomUUID();
        publishAndWait(published(flowId, 1));
        String text = jdbc.queryForObject("SELECT definition -> 'nodes' -> 1 ->> 'text' FROM flow_versions WHERE flow_id = ?", String.class, flowId);
        assertThat(text).isEqualTo("Hi {{contact.name}}!");
    }

    @Test
    void makesTheNewerVersionLiveAndTheOlderNot() {
        UUID flowId = UUID.randomUUID();
        publishAndWait(published(flowId, 1));
        publishAndWait(published(flowId, 2));
        assertThat(isLive(flowId, 1)).isFalse();
        assertThat(isLive(flowId, 2)).isTrue();
    }

    @Test
    void neverMakesALateOlderVersionLive() {
        UUID flowId = UUID.randomUUID();
        publishAndWait(published(flowId, 2));
        publishAndWait(published(flowId, 1));
        assertThat(isLive(flowId, 1)).isFalse();
        assertThat(isLive(flowId, 2)).isTrue();
    }

    @Test
    void storesAVersionDeliveredTwiceOnce(CapturedOutput output) {
        UUID flowId = UUID.randomUUID();
        FlowPublished event = published(flowId, 1);
        publishAndWait(event);
        send(FlowPublished.ROUTING_KEY, event);
        // A skipped duplicate changes nothing we could wait for, so the log line is the only sign it was handled
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Skipped flow " + flowId + " version 1"));
        assertThat(versionCount(flowId)).isEqualTo(1);
    }

    @Test
    void turnsOffTheVersionThatWasLive() {
        UUID flowId = UUID.randomUUID();
        publishAndWait(published(flowId, 1));
        send(FlowUnpublished.ROUTING_KEY, unpublished(flowId, 1));
        await().atMost(PATIENCE).until(() -> !isLive(flowId, 1));
    }

    @Test
    void turnsOffAVersionWhoseTurnOffArrivedFirst() {
        UUID flowId = UUID.randomUUID();
        send(FlowUnpublished.ROUTING_KEY, unpublished(flowId, 1));
        publishAndWait(published(flowId, 1));
        await().atMost(PATIENCE).until(() -> !isLive(flowId, 1));
    }

    @Test
    void movesAnEventWithoutAWorkspaceToTheDeadLetterQueue() {
        UUID flowId = UUID.randomUUID();
        FlowPublished withoutWorkspace = new FlowPublished(UUID.randomUUID(), null, Instant.now(), flowId, 1, "Welcome Bot", welcomeBot());
        send(FlowPublished.ROUTING_KEY, withoutWorkspace);
        Message deadLetter = rabbit.receive(MessagingConfig.FLOW_PUBLISHED_DEAD_LETTERS, PATIENCE.toMillis());
        assertThat(deadLetter).isNotNull();
        assertThat(new String(deadLetter.getBody())).contains(flowId.toString());
        assertThat(versionCount(flowId)).isZero();
    }

    private void send(String routingKey, Object event) {
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, routingKey, event);
    }

    private void publishAndWait(FlowPublished event) {
        send(FlowPublished.ROUTING_KEY, event);
        await().atMost(PATIENCE).until(() -> jdbc.queryForObject("SELECT count(*) FROM flow_versions WHERE flow_id = ? AND version = ?", Integer.class, event.flowId(), event.version()) == 1);
    }

    private boolean isLive(UUID flowId, int version) {
        return jdbc.queryForObject("SELECT live FROM flow_versions WHERE flow_id = ? AND version = ?", Boolean.class, flowId, version);
    }

    private int versionCount(UUID flowId) {
        return jdbc.queryForObject("SELECT count(*) FROM flow_versions WHERE flow_id = ?", Integer.class, flowId);
    }

    private static FlowPublished published(UUID flowId, int version) {
        return new FlowPublished(UUID.randomUUID(), WORKSPACE, Instant.now(), flowId, version, "Welcome Bot", welcomeBot());
    }

    private static FlowUnpublished unpublished(UUID flowId, int version) {
        return new FlowUnpublished(UUID.randomUUID(), WORKSPACE, Instant.now(), flowId, version);
    }

    private static FlowDefinition welcomeBot() {
        TriggerNode trigger = new TriggerNode("trigger", new Position(80, 160), List.of(new Keyword("hi", Keyword.Match.EXACT)));
        SendMessageNode reply = new SendMessageNode("m1", new Position(420, 160), "Hi {{contact.name}}!");
        return new FlowDefinition(List.of(trigger, reply), List.of(new FlowEdge("e1", "trigger", "next", "m1")));
    }
}

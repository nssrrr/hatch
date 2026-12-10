package com.hatch.engine.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.hatch.engine.TestcontainersConfiguration;
import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.events.FlowPublished;
import com.hatch.events.FlowUnpublished;
import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.events.flow.AskQuestionNode;
import com.hatch.events.flow.ConditionNode;
import com.hatch.events.flow.ConditionNode.Operator;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.Position;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.SetVariableNode;
import com.hatch.events.flow.TriggerNode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

// The whole road through the engine, as the other services see it: flow.published and message.received go in through
// RabbitMQ, and the bot's answers come out as message.send on a test queue. Each test has its own workspace, so flows
// from other tests never match its messages.
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class BotAnswersTests {

    private static final Duration PATIENCE = Duration.ofSeconds(10);
    private static final String PHONE_NUMBER_ID = "109876543210";
    private static final String SAM = "447700900123";

    private final RabbitTemplate rabbit;
    private final AmqpAdmin rabbitAdmin;
    private final JdbcTemplate jdbc;
    private final JsonMapper jsonMapper;
    private final UUID workspace = UUID.randomUUID();
    private Queue answers;

    BotAnswersTests(@Autowired RabbitTemplate rabbit, @Autowired AmqpAdmin rabbitAdmin, @Autowired JdbcTemplate jdbc, @Autowired JsonMapper jsonMapper) {
        this.rabbit = rabbit;
        this.rabbitAdmin = rabbitAdmin;
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
    }

    // Exclusive but not auto-delete: receive() unsubscribes after each message, which would delete an auto-delete queue
    @BeforeEach
    void listenForAnswers() {
        answers = new Queue("test.message.send." + UUID.randomUUID(), false, true, false);
        rabbitAdmin.declareQueue(answers);
        rabbitAdmin.declareBinding(BindingBuilder.bind(answers).to(new TopicExchange(MessagingConfig.EVENTS_EXCHANGE)).with(MessageSend.ROUTING_KEY));
    }

    @AfterEach
    void stopListening() {
        rabbitAdmin.deleteQueue(answers.getName());
    }

    @Test
    void answersAKeywordWithTheStepsMessage() {
        publishAndWait(UUID.randomUUID(), welcomeBot());
        receive(text("hi"));
        MessageSend answer = nextAnswer();
        assertThat(answer.text()).isEqualTo("Hi Sam! We're open 8 to 6.");
        assertThat(answer.to()).isEqualTo(SAM);
        assertThat(answer.phoneNumberId()).isEqualTo(PHONE_NUMBER_ID);
        assertThat(answer.workspaceId()).isEqualTo(workspace);
        assertThat(answer.type()).isEqualTo("text");
        assertThat(answer.sender()).isEqualTo(MessageSend.Sender.BOT);
    }

    @Test
    void answersWhateverTheCaseAndTheSpacesAround() {
        publishAndWait(UUID.randomUUID(), welcomeBot());
        receive(text("HI "));
        assertThat(nextAnswer().text()).isEqualTo("Hi Sam! We're open 8 to 6.");
    }

    @Test
    void answersNothingWhenNoKeywordMatches(CapturedOutput output) {
        publishAndWait(UUID.randomUUID(), welcomeBot());
        MessageReceived goodbye = text("goodbye");
        receive(goodbye);
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Message " + goodbye.wamid() + " starts no flow"));
        assertThat(answerCount()).isZero();
        assertThat(runCount()).isZero();
    }

    @Test
    void answersAMessageDeliveredTwiceOnce(CapturedOutput output) {
        publishAndWait(UUID.randomUUID(), welcomeBot());
        MessageReceived hi = text("hi");
        receive(hi);
        receive(hi);
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Skipped message " + hi.wamid() + ": already handled"));
        assertThat(answerCount()).isEqualTo(1);
        assertThat(runCount()).isEqualTo(1);
    }

    @Test
    void answersNothingOnceTheFlowIsTurnedOff(CapturedOutput output) {
        UUID flowId = UUID.randomUUID();
        publishAndWait(flowId, welcomeBot());
        send(FlowUnpublished.ROUTING_KEY, new FlowUnpublished(UUID.randomUUID(), workspace, Instant.now(), flowId, 1));
        await().atMost(PATIENCE).until(() -> !jdbc.queryForObject("SELECT live FROM flow_versions WHERE flow_id = ?", Boolean.class, flowId));
        MessageReceived hi = text("hi");
        receive(hi);
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Message " + hi.wamid() + " starts no flow"));
        assertThat(answerCount()).isZero();
    }

    @Test
    void recordsTheRunAsCompleted() {
        UUID flowId = UUID.randomUUID();
        publishAndWait(flowId, welcomeBot());
        MessageReceived hi = text("hi");
        receive(hi);
        nextAnswer();
        await().atMost(PATIENCE).until(() -> runCount() == 1);
        Map<String, Object> run = jdbc.queryForMap("SELECT flow_id, version, contact_wa_id, started_by_wamid, status FROM flow_runs WHERE workspace_id = ?", workspace);
        assertThat(run).containsAllEntriesOf(Map.of("flow_id", flowId, "version", 1, "contact_wa_id", SAM, "started_by_wamid", hi.wamid(), "status", "COMPLETED"));
    }

    @Test
    void followsTheLinesThroughEveryStepInOrder() {
        SendMessageNode second = new SendMessageNode("m2", new Position(760, 160), "What can I do for you?");
        FlowDefinition twoSteps = definition(List.of(trigger(), opening(), second), List.of(line("trigger", "m1"), line("m1", "m2")));
        publishAndWait(UUID.randomUUID(), twoSteps);
        receive(text("hi"));
        MessageSend first = nextAnswer();
        MessageSend then = nextAnswer();
        assertThat(List.of(first.text(), then.text())).containsExactly("Hi Sam! We're open 8 to 6.", "What can I do for you?");
        assertThat(first.messageId()).isNotEqualTo(then.messageId());
    }

    @Test
    void failsARunWhoseLineGoesBackIntoTheTrigger() {
        FlowDefinition backToTrigger = definition(List.of(trigger(), opening()), List.of(line("trigger", "m1"), line("m1", "trigger")));
        publishAndWait(UUID.randomUUID(), backToTrigger);
        receive(text("hi"));
        nextAnswer();
        await().atMost(PATIENCE).until(() -> "FAILED".equals(runStatus()));
        assertThat(jdbc.queryForObject("SELECT failure_reason FROM flow_runs WHERE workspace_id = ?", String.class, workspace)).contains("trigger");
    }

    @Test
    void stopsARunThatGoesRoundInCircles() {
        FlowDefinition circle = definition(List.of(trigger(), opening()), List.of(line("trigger", "m1"), line("m1", "m1")));
        publishAndWait(UUID.randomUUID(), circle);
        receive(text("hi"));
        await().atMost(PATIENCE).until(() -> "FAILED".equals(runStatus()));
        await().atMost(PATIENCE).until(() -> answerCount() == FlowRunner.MAX_STEPS);
        assertThat(jdbc.queryForObject("SELECT failure_reason FROM flow_runs WHERE workspace_id = ?", String.class, workspace)).startsWith("Stopped after 50 steps");
    }

    @Test
    void asksTheQuestionAndWaitsForTheAnswer() {
        publishAndWait(UUID.randomUUID(), nameBot("Nice to meet you, {{vars.name}}!"));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("What's your name, Sam?");
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
        assertThat(jdbc.queryForObject("SELECT waiting_node_id FROM flow_runs WHERE workspace_id = ?", String.class, workspace)).isEqualTo("q1");
        assertThat(answerCount()).isZero();
    }

    @Test
    void carriesOnWithTheAnswerKeptInItsVariable() {
        publishAndWait(UUID.randomUUID(), nameBot("Nice to meet you, {{vars.name}}!"));
        receive(text("hi"));
        nextAnswer();
        receive(text("Sam Smith"));
        assertThat(nextAnswer().text()).isEqualTo("Nice to meet you, Sam Smith!");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
        assertThat(jdbc.queryForObject("SELECT variables ->> 'name' FROM flow_runs WHERE workspace_id = ?", String.class, workspace)).isEqualTo("Sam Smith");
        assertThat(runCount()).isEqualTo(1);
    }

    // Documents the race in 010's risks: a second message right behind the first is the answer, even if it's a keyword
    @Test
    void takesTwoQuickMessagesAsTheQuestionAndItsAnswer() {
        publishAndWait(UUID.randomUUID(), nameBot("Nice to meet you, {{vars.name}}!"));
        receive(text("hi"));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("What's your name, Sam?");
        assertThat(nextAnswer().text()).isEqualTo("Nice to meet you, hi!");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
        assertThat(runCount()).isEqualTo(1);
    }

    @Test
    void answersNothingWhenTheBotIsTurnedOffWhileItWaits(CapturedOutput output) {
        UUID flowId = UUID.randomUUID();
        publishAndWait(flowId, nameBot("Nice to meet you, {{vars.name}}!"));
        receive(text("hi"));
        nextAnswer();
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
        send(FlowUnpublished.ROUTING_KEY, new FlowUnpublished(UUID.randomUUID(), workspace, Instant.now(), flowId, 1));
        await().atMost(PATIENCE).until(() -> "CANCELLED".equals(runStatus()));
        MessageReceived name = text("Sam");
        receive(name);
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Message " + name.wamid() + " starts no flow"));
        assertThat(answerCount()).isZero();
    }

    @Test
    void startsAgainWhenTheQuestionWaitedLongerThanADay() {
        publishAndWait(UUID.randomUUID(), nameBot("Nice to meet you, {{vars.name}}!"));
        receive(text("hi"));
        nextAnswer();
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
        jdbc.update("UPDATE flow_runs SET waiting_since = now() - interval '25 hours' WHERE workspace_id = ?", workspace);
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("What's your name, Sam?");
        await().atMost(PATIENCE).until(() -> runCount() == 2);
        List<String> statuses = jdbc.queryForList("SELECT status FROM flow_runs WHERE workspace_id = ? ORDER BY started_at", String.class, workspace);
        assertThat(statuses).containsExactly("EXPIRED", "WAITING");
    }

    @Test
    void keepsAWaitingRunOnItsVersionWhenANewOneGoesLive() {
        UUID flowId = UUID.randomUUID();
        publishAndWait(flowId, nameBot("Nice to meet you, {{vars.name}}!"));
        receive(text("hi"));
        nextAnswer();
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
        publishAndWait(flowId, 2, nameBot("Welcome back, {{vars.name}}!"));
        receive(text("Sam"));
        assertThat(nextAnswer().text()).isEqualTo("Nice to meet you, Sam!");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
        assertThat(jdbc.queryForObject("SELECT version FROM flow_runs WHERE workspace_id = ?", Integer.class, workspace)).isEqualTo(1);
    }

    @Test
    void followsYesWhenTheAnswerMatches() {
        publishAndWait(UUID.randomUUID(), menuBot());
        receive(text("hi"));
        nextAnswer();
        receive(text(" Yes "));
        assertThat(nextAnswer().text()).isEqualTo("Here's the menu.");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
    }

    @Test
    void followsNoIntoTheNextCondition() {
        publishAndWait(UUID.randomUUID(), menuBot());
        receive(text("hi"));
        nextAnswer();
        receive(text("No thanks"));
        assertThat(nextAnswer().text()).isEqualTo("OK!");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
    }

    @Test
    void asksAgainWhenNeitherConditionHolds() {
        publishAndWait(UUID.randomUUID(), menuBot());
        receive(text("hi"));
        nextAnswer();
        receive(text("maybe"));
        assertThat(nextAnswer().text()).isEqualTo("Would you like the menu?");
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()) && answerCount() == 0);
        receive(text("yes"));
        assertThat(nextAnswer().text()).isEqualTo("Here's the menu.");
    }

    @Test
    void sendsAValueKeptByASetVariable() {
        SetVariableNode greeting = new SetVariableNode("s1", new Position(420, 160), "greeting", "Hello {{contact.name}}");
        SendMessageNode reply = new SendMessageNode("m2", new Position(760, 160), "{{vars.greeting}}!");
        publishAndWait(UUID.randomUUID(), definition(List.of(trigger(), greeting, reply), List.of(line("trigger", "s1"), line("s1", "m2"))));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Hello Sam!");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
        assertThat(runVariables()).isEqualTo("{\"greeting\": \"Hello Sam\"}");
    }

    @Test
    void changesAnAnswerWithASetVariable() {
        SetVariableNode title = new SetVariableNode("s1", new Position(760, 160), "name", "Dr {{vars.name}}");
        AskQuestionNode question = new AskQuestionNode("q1", new Position(420, 160), "What's your name?", "name");
        SendMessageNode reply = new SendMessageNode("m2", new Position(1100, 160), "Hello {{vars.name}}");
        publishAndWait(UUID.randomUUID(), definition(List.of(trigger(), question, title, reply), List.of(line("trigger", "q1"), line("q1", "s1"), line("s1", "m2"))));
        receive(text("hi"));
        nextAnswer();
        receive(text("Sam"));
        assertThat(nextAnswer().text()).isEqualTo("Hello Dr Sam");
    }

    @Test
    void movesAMessageWithoutAWorkspaceToTheDeadLetterQueue() {
        MessageReceived withoutWorkspace = new MessageReceived(UUID.randomUUID(), null, Instant.now(), "wamid.nowhere", PHONE_NUMBER_ID, SAM, "Sam", "text", "hi", Instant.now());
        send(MessageReceived.ROUTING_KEY, withoutWorkspace);
        Message deadLetter = rabbit.receive(MessagingConfig.MESSAGE_RECEIVED_DEAD_LETTERS, PATIENCE.toMillis());
        assertThat(deadLetter).isNotNull();
        assertThat(new String(deadLetter.getBody())).contains("wamid.nowhere");
    }

    private void send(String routingKey, Object event) {
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, routingKey, event);
    }

    private void receive(MessageReceived message) {
        send(MessageReceived.ROUTING_KEY, message);
    }

    private void publishAndWait(UUID flowId, FlowDefinition definition) {
        publishAndWait(flowId, 1, definition);
    }

    private void publishAndWait(UUID flowId, int version, FlowDefinition definition) {
        send(FlowPublished.ROUTING_KEY, new FlowPublished(UUID.randomUUID(), workspace, Instant.now(), flowId, version, "Welcome Bot", definition));
        await().atMost(PATIENCE).until(() -> jdbc.queryForObject("SELECT count(*) FROM flow_versions WHERE flow_id = ? AND version = ?", Integer.class, flowId, version) == 1);
    }

    private MessageSend nextAnswer() {
        Message message = rabbit.receive(answers.getName(), PATIENCE.toMillis());
        assertThat(message).as("an answer on message.send").isNotNull();
        return jsonMapper.readValue(message.getBody(), MessageSend.class);
    }

    private long answerCount() {
        return rabbitAdmin.getQueueInfo(answers.getName()).getMessageCount();
    }

    private int runCount() {
        return jdbc.queryForObject("SELECT count(*) FROM flow_runs WHERE workspace_id = ?", Integer.class, workspace);
    }

    private String runStatus() {
        return jdbc.queryForObject("SELECT max(status) FROM flow_runs WHERE workspace_id = ?", String.class, workspace);
    }

    private String runVariables() {
        return jdbc.queryForObject("SELECT max(variables::text) FROM flow_runs WHERE workspace_id = ?", String.class, workspace);
    }

    private MessageReceived text(String text) {
        return new MessageReceived(UUID.randomUUID(), workspace, Instant.now(), "wamid." + UUID.randomUUID(), PHONE_NUMBER_ID, SAM, "Sam", "text", text, Instant.now());
    }

    private static FlowDefinition welcomeBot() {
        return definition(List.of(trigger(), opening()), List.of(line("trigger", "m1")));
    }

    // "hi" → "What's your name, Sam?" → the answer goes into name → thanks
    private static FlowDefinition nameBot(String thanks) {
        AskQuestionNode question = new AskQuestionNode("q1", new Position(420, 160), "What's your name, {{contact.name}}?", "name");
        SendMessageNode reply = new SendMessageNode("m2", new Position(760, 160), thanks);
        return definition(List.of(trigger(), question, reply), List.of(line("trigger", "q1"), line("q1", "m2")));
    }

    // "hi" → "Would you like the menu?" → yes: the menu; contains "no": "OK!"; anything else: the question again
    private static FlowDefinition menuBot() {
        AskQuestionNode question = new AskQuestionNode("q1", new Position(420, 160), "Would you like the menu?", "choice");
        ConditionNode saysYes = new ConditionNode("c1", new Position(760, 160), "choice", Operator.IS, "yes");
        ConditionNode saysNo = new ConditionNode("c2", new Position(760, 360), "choice", Operator.CONTAINS, "no");
        SendMessageNode menu = new SendMessageNode("menu", new Position(1100, 160), "Here's the menu.");
        SendMessageNode ok = new SendMessageNode("ok", new Position(1100, 360), "OK!");
        List<FlowEdge> edges = List.of(line("trigger", "q1"), line("q1", "c1"), line("c1", "yes", "menu"), line("c1", "no", "c2"), line("c2", "yes", "ok"), line("c2", "no", "q1"));
        return definition(List.of(trigger(), question, saysYes, saysNo, menu, ok), edges);
    }

    private static TriggerNode trigger() {
        return new TriggerNode("trigger", new Position(80, 160), List.of(new Keyword("hi", Keyword.Match.EXACT), new Keyword("hello", Keyword.Match.EXACT)));
    }

    private static SendMessageNode opening() {
        return new SendMessageNode("m1", new Position(420, 160), "Hi {{contact.name}}! We're open 8 to 6.");
    }

    private static FlowEdge line(String from, String to) {
        return line(from, "next", to);
    }

    private static FlowEdge line(String from, String port, String to) {
        return new FlowEdge("e-" + from + "-" + port + "-" + to, from, port, to);
    }

    private static FlowDefinition definition(List<FlowNode> nodes, List<FlowEdge> edges) {
        return new FlowDefinition(nodes, edges);
    }
}

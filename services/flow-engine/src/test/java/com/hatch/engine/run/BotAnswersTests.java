package com.hatch.engine.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.hatch.engine.TestcontainersConfiguration;
import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.events.ConversationHandedBack;
import com.hatch.events.ConversationHandedOver;
import com.hatch.events.ConversationTakenOver;
import com.hatch.events.FlowPublished;
import com.hatch.events.FlowRunCompleted;
import com.hatch.events.FlowUnpublished;
import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.events.flow.AskQuestionNode;
import com.hatch.events.flow.ButtonsNode;
import com.hatch.events.flow.Choice;
import com.hatch.events.flow.DelayNode;
import com.hatch.events.flow.HandOverNode;
import com.hatch.events.flow.ListNode;
import com.hatch.events.flow.ConditionNode;
import com.hatch.events.flow.ConditionNode.Operator;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.ParseNode;
import com.hatch.events.flow.ParseNode.Kind;
import com.hatch.events.flow.Position;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.SendTemplateNode;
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
    private final DueRuns dueRuns;
    private final UUID workspace = UUID.randomUUID();
    private Queue answers;
    private Queue handovers;
    private Queue completions;

    BotAnswersTests(@Autowired RabbitTemplate rabbit, @Autowired AmqpAdmin rabbitAdmin, @Autowired JdbcTemplate jdbc, @Autowired JsonMapper jsonMapper, @Autowired DueRuns dueRuns) {
        this.rabbit = rabbit;
        this.rabbitAdmin = rabbitAdmin;
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
        this.dueRuns = dueRuns;
    }

    // Exclusive but not auto-delete: receive() unsubscribes after each message, which would delete an auto-delete queue
    @BeforeEach
    void listenForEvents() {
        answers = listenTo(MessageSend.ROUTING_KEY);
        handovers = listenTo(ConversationHandedOver.ROUTING_KEY);
        completions = listenTo(FlowRunCompleted.ROUTING_KEY);
    }

    private Queue listenTo(String routingKey) {
        Queue queue = new Queue("test." + routingKey + "." + UUID.randomUUID(), false, true, false);
        rabbitAdmin.declareQueue(queue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EVENTS_EXCHANGE)).with(routingKey));
        return queue;
    }

    @AfterEach
    void stopListening() {
        rabbitAdmin.deleteQueue(answers.getName());
        rabbitAdmin.deleteQueue(handovers.getName());
        rabbitAdmin.deleteQueue(completions.getName());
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
    void handsTheChatToTheTeamWithTheNoteFilledIn() {
        UUID flowId = UUID.randomUUID();
        publishAndWait(flowId, helpBot());
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Hi Sam! We're open 8 to 6.");
        ConversationHandedOver handedOver = nextHandover();
        assertThat(handedOver.workspaceId()).isEqualTo(workspace);
        assertThat(handedOver.phoneNumberId()).isEqualTo(PHONE_NUMBER_ID);
        assertThat(handedOver.contactWaId()).isEqualTo(SAM);
        assertThat(handedOver.flowId()).isEqualTo(flowId);
        assertThat(handedOver.flowName()).isEqualTo("Welcome Bot");
        assertThat(handedOver.note()).isEqualTo("Sam wants a person");
        assertThat(runStatus()).isEqualTo("COMPLETED");
    }

    @Test
    void staysQuietOnceTheChatIsHandedOver(CapturedOutput output) {
        publishAndWait(UUID.randomUUID(), helpBot());
        receive(text("hi"));
        nextAnswer();
        nextHandover();
        MessageReceived again = text("hi");
        receive(again);
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Message " + again.wamid() + " starts no flow: the team has this chat"));
        assertThat(answerCount()).isZero();
        assertThat(runCount()).isEqualTo(1);
    }

    @Test
    void cancelsAWaitingRunWhenAnAgentTakesTheChat(CapturedOutput output) {
        publishAndWait(UUID.randomUUID(), nameBot("Nice to meet you, {{vars.name}}!"));
        receive(text("hi"));
        nextAnswer();
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
        send(ConversationTakenOver.ROUTING_KEY, takenOverAt(Instant.now()));
        await().atMost(PATIENCE).until(() -> "CANCELLED".equals(runStatus()));
        MessageReceived answer = text("Sam");
        receive(answer);
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Message " + answer.wamid() + " starts no flow: the team has this chat"));
        assertThat(answerCount()).isZero();
    }

    @Test
    void answersAgainOnceTheChatIsHandedBack(CapturedOutput output) {
        publishAndWait(UUID.randomUUID(), helpBot());
        receive(text("hi"));
        nextAnswer();
        nextHandover();
        send(ConversationHandedBack.ROUTING_KEY, handedBackAt(Instant.now()));
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Bots answer the chat with " + SAM));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Hi Sam! We're open 8 to 6.");
    }

    @Test
    void keepsTheHandBackWhenItsTakeoverArrivesLate(CapturedOutput output) {
        publishAndWait(UUID.randomUUID(), welcomeBot());
        Instant now = Instant.now();
        send(ConversationHandedBack.ROUTING_KEY, handedBackAt(now));
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Bots answer the chat with " + SAM));
        send(ConversationTakenOver.ROUTING_KEY, takenOverAt(now.minusSeconds(5)));
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Skipped takeover"));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Hi Sam! We're open 8 to 6.");
    }

    @Test
    void sleepsOnADelayAndCarriesOnWhenItIsOver() {
        publishAndWait(UUID.randomUUID(), remindBot());
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Hi Sam! We're open 8 to 6.");
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
        assertThat(jdbc.queryForObject("SELECT wake_at > now() + interval '50 seconds' FROM flow_runs WHERE workspace_id = ?", Boolean.class, workspace)).isTrue();
        delayIsOver();
        dueRuns.wakeDueRuns();
        assertThat(nextAnswer().text()).isEqualTo("Sam, here's your reminder!");
        assertThat(runStatus()).isEqualTo("COMPLETED");
    }

    @Test
    void wakesNoRunBeforeItsDelayIsOver() {
        publishAndWait(UUID.randomUUID(), remindBot());
        receive(text("hi"));
        nextAnswer();
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
        dueRuns.wakeDueRuns();
        assertThat(runStatus()).isEqualTo("WAITING");
        assertThat(answerCount()).isZero();
    }

    @Test
    void startsNothingWhileARunIsInADelay(CapturedOutput output) {
        publishAndWait(UUID.randomUUID(), remindBot());
        receive(text("hi"));
        nextAnswer();
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
        MessageReceived hello = text("hello");
        receive(hello);
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Message " + hello.wamid() + " starts no flow: run"));
        assertThat(answerCount()).isZero();
        assertThat(runCount()).isEqualTo(1);
    }

    @Test
    void answersAQuickReplyTappedUnderATemplateLikeATypedKeyword() {
        publishAndWait(UUID.randomUUID(), welcomeBot());
        receive(new MessageReceived(UUID.randomUUID(), workspace, Instant.now(), "wamid." + UUID.randomUUID(), PHONE_NUMBER_ID, SAM, "Sam", "button", "Hi", Instant.now(), null));
        assertThat(nextAnswer().text()).isEqualTo("Hi Sam! We're open 8 to 6.");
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
    void announcesACompletedRun() {
        UUID flowId = UUID.randomUUID();
        publishAndWait(flowId, welcomeBot());
        receive(text("hi"));
        FlowRunCompleted completed = nextCompletion();
        assertThat(completed.workspaceId()).isEqualTo(workspace);
        assertThat(completed.flowId()).isEqualTo(flowId);
        assertThat(completed.version()).isEqualTo(1);
        assertThat(completed.runId()).isEqualTo(jdbc.queryForObject("SELECT id FROM flow_runs WHERE workspace_id = ?", UUID.class, workspace));
    }

    @Test
    void announcesARunOnDelayOnlyOnceItFinishes() {
        publishAndWait(UUID.randomUUID(), remindBot());
        receive(text("hi"));
        nextAnswer();
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
        assertThat(completionCount()).isZero();
        delayIsOver();
        dueRuns.wakeDueRuns();
        assertThat(nextCompletion().runId()).isNotNull();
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
    void sendsATemplateWithItsBlanksFilledInFromTheRun() {
        publishAndWait(UUID.randomUUID(), orderReadyBot());
        receive(text("hi"));
        nextAnswer();
        receive(text("#2001\nthanks"));
        MessageSend template = nextAnswer();
        assertThat(template.type()).isEqualTo("template");
        assertThat(template.sender()).isEqualTo(MessageSend.Sender.BOT);
        assertThat(template.template()).isEqualTo(new MessageSend.Template("order_ready", "en_US", List.of("#2001 thanks"), List.of("Sam", "#2001 thanks")));
        assertThat(template.text()).isEqualTo("Hi Sam, your order #2001 thanks is ready, Sam");
    }

    @Test
    void failsARunWhoseTemplateValueComesOutEmpty() {
        SendTemplateNode empty = new SendTemplateNode("t1", new Position(420, 160), "order_ready", "en_US", null, "Hi {{1}}", List.of(), List.of("{{vars.nothing}}"), false, List.of(), null);
        publishAndWait(UUID.randomUUID(), definition(List.of(trigger(), empty), List.of(line("trigger", "t1"))));
        receive(text("hi"));
        await().atMost(PATIENCE).until(() -> "FAILED".equals(runStatus()));
        assertThat(answerCount()).isZero();
        assertThat(jdbc.queryForObject("SELECT failure_reason FROM flow_runs WHERE workspace_id = ?", String.class, workspace)).isEqualTo("{{1}} in the message of template order_ready came out empty in step t1");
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
    void sendsButtonsAndWaitsForATap() {
        publishAndWait(UUID.randomUUID(), pickUpBot());
        receive(text("hi"));
        MessageSend buttons = nextAnswer();
        assertThat(buttons.type()).isEqualTo("interactive");
        assertThat(buttons.text()).isEqualTo("Pick up or delivery, Sam?");
        assertThat(buttons.interactive().kind()).isEqualTo("buttons");
        assertThat(buttons.interactive().choices()).extracting(MessageSend.Interactive.Choice::id).containsExactly("b1:pickup", "b1:delivery");
        assertThat(buttons.interactive().choices()).extracting(MessageSend.Interactive.Choice::title).containsExactly("Pick up", "Delivery");
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
    }

    @Test
    void leavesButtonsByTheTappedOnesOutput() {
        publishAndWait(UUID.randomUUID(), pickUpBot());
        receive(text("hi"));
        nextAnswer();
        receive(tap("Delivery", "b1:delivery"));
        assertThat(nextAnswer().text()).isEqualTo("We'll bring it round.");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
        assertThat(jdbc.queryForObject("SELECT variables ->> 'how' FROM flow_runs WHERE workspace_id = ?", String.class, workspace)).isEqualTo("Delivery");
    }

    @Test
    void leavesButtonsByOtherWhenTheCustomerTypes() {
        publishAndWait(UUID.randomUUID(), pickUpBot());
        receive(text("hi"));
        nextAnswer();
        receive(text("tomorrow"));
        assertThat(nextAnswer().text()).isEqualTo("Please tap one of the buttons.");
    }

    @Test
    void leavesButtonsByOtherWhenTheTapIsOnAnotherStepsButton() {
        publishAndWait(UUID.randomUUID(), pickUpBot());
        receive(text("hi"));
        nextAnswer();
        receive(tap("Pick up", "b9:pickup"));
        assertThat(nextAnswer().text()).isEqualTo("Please tap one of the buttons.");
    }

    @Test
    void sendsAListWithItsButtonLabelAndDescriptions() {
        publishAndWait(UUID.randomUUID(), breadBot());
        receive(text("hi"));
        MessageSend list = nextAnswer();
        assertThat(list.type()).isEqualTo("interactive");
        assertThat(list.interactive().kind()).isEqualTo("list");
        assertThat(list.interactive().buttonLabel()).isEqualTo("See the breads");
        assertThat(list.interactive().choices()).extracting(MessageSend.Interactive.Choice::id).containsExactly("l1:sourdough", "l1:rye");
        assertThat(list.interactive().choices()).extracting(MessageSend.Interactive.Choice::description).containsExactly("Our house loaf", null);
    }

    @Test
    void leavesAListByThePickedChoicesOutput() {
        publishAndWait(UUID.randomUUID(), breadBot());
        receive(text("hi"));
        nextAnswer();
        receive(tap("Rye", "l1:rye"));
        assertThat(nextAnswer().text()).isEqualTo("Rye it is.");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
    }

    @Test
    void sendsATemplateAndWaitsForATapOnAQuickReply() {
        publishAndWait(UUID.randomUUID(), collectBot());
        receive(text("hi"));
        assertThat(nextAnswer().template().name()).isEqualTo("order_ready");
        await().atMost(PATIENCE).until(() -> "WAITING".equals(runStatus()));
    }

    @Test
    void leavesATemplateByTheTappedQuickRepliesOutput() {
        publishAndWait(UUID.randomUUID(), collectBot());
        receive(text("hi"));
        nextAnswer();
        receive(quickReply("Need more time"));
        assertThat(nextAnswer().text()).isEqualTo("No rush, we'll keep it until 6.");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
        assertThat(jdbc.queryForObject("SELECT variables ->> 'reply' FROM flow_runs WHERE workspace_id = ?", String.class, workspace)).isEqualTo("Need more time");
    }

    @Test
    void leavesATemplateByOtherWhenTheCustomerTypes() {
        publishAndWait(UUID.randomUUID(), collectBot());
        receive(text("hi"));
        nextAnswer();
        receive(text("Need more time"));
        assertThat(nextAnswer().text()).isEqualTo("Tap a button under the message, please.");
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
    void readsANumberOutOfTheAnswer() {
        publishAndWait(UUID.randomUUID(), tableBot());
        receive(text("hi"));
        nextAnswer();
        receive(text("we'll be 4 of us"));
        assertThat(nextAnswer().text()).isEqualTo("Great, a table for 4! See you soon.");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
        assertThat(runVariables()).isEqualTo("{\"guests\": \"4\"}");
    }

    @Test
    void asksAgainWhenTheAnswerHasNoNumber() {
        publishAndWait(UUID.randomUUID(), tableBot());
        receive(text("hi"));
        nextAnswer();
        receive(text("lots"));
        assertThat(nextAnswer().text()).isEqualTo("Sorry, I didn't catch a number.");
        assertThat(nextAnswer().text()).isEqualTo("How many people is the table for?");
        receive(text("12"));
        assertThat(nextAnswer().text()).isEqualTo("For groups over 8, please call us.");
    }

    @Test
    void movesAMessageWithoutAWorkspaceToTheDeadLetterQueue() {
        MessageReceived withoutWorkspace = new MessageReceived(UUID.randomUUID(), null, Instant.now(), "wamid.nowhere", PHONE_NUMBER_ID, SAM, "Sam", "text", "hi", Instant.now(), null);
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

    private ConversationHandedOver nextHandover() {
        Message message = rabbit.receive(handovers.getName(), PATIENCE.toMillis());
        assertThat(message).as("a conversation.handed_over").isNotNull();
        return jsonMapper.readValue(message.getBody(), ConversationHandedOver.class);
    }

    private FlowRunCompleted nextCompletion() {
        Message message = rabbit.receive(completions.getName(), PATIENCE.toMillis());
        assertThat(message).as("a flow.run.completed").isNotNull();
        return jsonMapper.readValue(message.getBody(), FlowRunCompleted.class);
    }

    private long answerCount() {
        return rabbitAdmin.getQueueInfo(answers.getName()).getMessageCount();
    }

    private long completionCount() {
        return rabbitAdmin.getQueueInfo(completions.getName()).getMessageCount();
    }

    private void delayIsOver() {
        jdbc.update("UPDATE flow_runs SET wake_at = now() - interval '1 second' WHERE workspace_id = ?", workspace);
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

    private ConversationTakenOver takenOverAt(Instant at) {
        return new ConversationTakenOver(UUID.randomUUID(), workspace, at, PHONE_NUMBER_ID, SAM, "Ahmad");
    }

    private ConversationHandedBack handedBackAt(Instant at) {
        return new ConversationHandedBack(UUID.randomUUID(), workspace, at, PHONE_NUMBER_ID, SAM, "Ahmad");
    }

    private MessageReceived text(String text) {
        return new MessageReceived(UUID.randomUUID(), workspace, Instant.now(), "wamid." + UUID.randomUUID(), PHONE_NUMBER_ID, SAM, "Sam", "text", text, Instant.now(), null);
    }

    // A quick reply tapped under a template: Meta's "button" message, its text as the payload
    private MessageReceived quickReply(String text) {
        return new MessageReceived(UUID.randomUUID(), workspace, Instant.now(), "wamid." + UUID.randomUUID(), PHONE_NUMBER_ID, SAM, "Sam", "button", text, Instant.now(), text);
    }

    private MessageReceived tap(String title, String choiceId) {
        return new MessageReceived(UUID.randomUUID(), workspace, Instant.now(), "wamid." + UUID.randomUUID(), PHONE_NUMBER_ID, SAM, "Sam", "interactive", title, Instant.now(), choiceId);
    }

    // "hi" → the opening → a 1 minute Delay → "Sam, here's your reminder!"
    private static FlowDefinition remindBot() {
        DelayNode delay = new DelayNode("d1", new Position(760, 160), 1, DelayNode.Unit.MINUTES);
        SendMessageNode reminder = new SendMessageNode("m2", new Position(1100, 160), "{{contact.name}}, here's your reminder!");
        return definition(List.of(trigger(), opening(), delay, reminder), List.of(line("trigger", "m1"), line("m1", "d1"), line("d1", "m2")));
    }

    // "hi" → the opening message → handed to the team
    private static FlowDefinition helpBot() {
        HandOverNode handOver = new HandOverNode("h1", new Position(760, 160), "{{contact.name}} wants a person");
        return definition(List.of(trigger(), opening(), handOver), List.of(line("trigger", "m1"), line("m1", "h1")));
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

    // product.md's table bot: "hi" → how many → a number in guests? found: more than 8? call us / a table for N;
    // not found: "Sorry…" and the question again
    private static FlowDefinition tableBot() {
        AskQuestionNode question = new AskQuestionNode("q1", new Position(420, 160), "How many people is the table for?", "guests");
        ParseNode number = new ParseNode("p1", new Position(760, 160), "guests", Kind.NUMBER, "guests");
        ConditionNode big = new ConditionNode("c1", new Position(1100, 160), "guests", Operator.GREATER_THAN, "8");
        SendMessageNode call = new SendMessageNode("call", new Position(1440, 60), "For groups over 8, please call us.");
        SendMessageNode table = new SendMessageNode("table", new Position(1440, 260), "Great, a table for {{vars.guests}}! See you soon.");
        SendMessageNode sorry = new SendMessageNode("sorry", new Position(1100, 400), "Sorry, I didn't catch a number.");
        List<FlowEdge> edges = List.of(line("trigger", "q1"), line("q1", "p1"), line("p1", "found", "c1"), line("p1", "notFound", "sorry"), line("sorry", "q1"), line("c1", "yes", "call"), line("c1", "no", "table"));
        return definition(List.of(trigger(), question, number, big, call, table, sorry), edges);
    }

    // "hi" → the order number → order_ready, filled in with the contact's name and the number
    private static FlowDefinition orderReadyBot() {
        AskQuestionNode question = new AskQuestionNode("q1", new Position(420, 160), "What's your order number?", "order");
        SendTemplateNode orderReady = new SendTemplateNode("t1", new Position(760, 160), "order_ready", "en_US", "Order {{1}}", "Hi {{1}}, your order {{2}} is ready, {{1}}", List.of("{{vars.order}}"), List.of("{{contact.name}}", "{{vars.order}}"), false, List.of(), null);
        return definition(List.of(trigger(), question, orderReady), List.of(line("trigger", "q1"), line("q1", "t1")));
    }

    // "hi" → order_ready, waiting for a tap kept in reply → "On my way": "See you soon!"; "Need more time": "No rush…";
    // anything else: "Tap a button under the message, please."
    private static FlowDefinition collectBot() {
        SendTemplateNode orderReady = new SendTemplateNode("t1", new Position(420, 160), "order_ready", "en_US", null, "Hi {{1}}, your order {{2}} is ready.", List.of(), List.of("{{contact.name}}", "#1042"), true, List.of("On my way", "Need more time"), "reply");
        SendMessageNode onMyWay = new SendMessageNode("m2", new Position(760, 60), "See you soon!");
        SendMessageNode later = new SendMessageNode("m3", new Position(760, 200), "No rush, we'll keep it until 6.");
        SendMessageNode other = new SendMessageNode("m4", new Position(760, 340), "Tap a button under the message, please.");
        List<FlowEdge> edges = List.of(line("trigger", "t1"), line("t1", "On my way", "m2"), line("t1", "Need more time", "m3"), line("t1", "other", "m4"));
        return definition(List.of(trigger(), orderReady, onMyWay, later, other), edges);
    }

    // "hi" → "Pick up or delivery?" with two buttons, kept in how → pick up: "See you soon."; delivery: "We'll bring it
    // round."; anything else: "Please tap one of the buttons."
    private static FlowDefinition pickUpBot() {
        ButtonsNode buttons = new ButtonsNode("b1", new Position(420, 160), "Pick up or delivery, {{contact.name}}?", List.of(new Choice("pickup", "Pick up", null), new Choice("delivery", "Delivery", null)), "how");
        SendMessageNode pickUp = new SendMessageNode("m2", new Position(760, 60), "See you soon.");
        SendMessageNode delivery = new SendMessageNode("m3", new Position(760, 200), "We'll bring it round.");
        SendMessageNode other = new SendMessageNode("m4", new Position(760, 340), "Please tap one of the buttons.");
        List<FlowEdge> edges = List.of(line("trigger", "b1"), line("b1", "pickup", "m2"), line("b1", "delivery", "m3"), line("b1", "other", "m4"));
        return definition(List.of(trigger(), buttons, pickUp, delivery, other), edges);
    }

    // "hi" → a list of breads behind "See the breads" → sourdough or rye each answer, nothing is kept
    private static FlowDefinition breadBot() {
        ListNode list = new ListNode("l1", new Position(420, 160), "Which bread?", "See the breads", List.of(new Choice("sourdough", "Sourdough", "Our house loaf"), new Choice("rye", "Rye", null)), "");
        SendMessageNode sourdough = new SendMessageNode("m2", new Position(760, 60), "Sourdough it is.");
        SendMessageNode rye = new SendMessageNode("m3", new Position(760, 200), "Rye it is.");
        return definition(List.of(trigger(), list, sourdough, rye), List.of(line("trigger", "l1"), line("l1", "sourdough", "m2"), line("l1", "rye", "m3")));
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

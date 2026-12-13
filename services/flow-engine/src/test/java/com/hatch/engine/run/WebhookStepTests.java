package com.hatch.engine.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.hatch.engine.TestcontainersConfiguration;
import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.engine.secret.WebhookSecrets;
import com.hatch.engine.tenancy.WorkspaceScope;
import com.hatch.events.ConversationTakenOver;
import com.hatch.events.FlowPublished;
import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.Position;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.SetVariableNode;
import com.hatch.events.flow.TriggerNode;
import com.hatch.events.flow.WebhookNode;
import com.hatch.events.flow.WebhookNode.Save;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// A bot with a Webhook step, end to end: the message comes in through RabbitMQ, the call goes to a plain http server in
// the test (allowed on localhost for the tests only), and the bot's answer comes out as message.send.
@SpringBootTest(properties = { "hatch.engine.webhooks.allow-localhost-for-tests=true", TestcontainersConfiguration.ENCRYPTION_KEY })
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class WebhookStepTests {

    private static final Duration PATIENCE = Duration.ofSeconds(10);
    private static final String PHONE_NUMBER_ID = "109876543210";
    private static final String SAM = "447700900123";

    private final RabbitTemplate rabbit;
    private final AmqpAdmin rabbitAdmin;
    private final JdbcTemplate jdbc;
    private final JsonMapper jsonMapper;
    private final DueRuns dueRuns;
    private final WebhookSecrets secrets;
    private final UUID workspace = UUID.randomUUID();
    private final BlockingQueue<Call> calls = new LinkedBlockingQueue<>();
    private final CountDownLatch release = new CountDownLatch(1);
    private volatile int answerStatus = 200;
    private volatile String answerBody = "";
    private volatile boolean holdAnswer = false;
    private HttpServer business;
    private Queue answers;

    WebhookStepTests(@Autowired RabbitTemplate rabbit, @Autowired AmqpAdmin rabbitAdmin, @Autowired JdbcTemplate jdbc, @Autowired JsonMapper jsonMapper, @Autowired DueRuns dueRuns, @Autowired WebhookSecrets secrets) {
        this.rabbit = rabbit;
        this.rabbitAdmin = rabbitAdmin;
        this.jdbc = jdbc;
        this.jsonMapper = jsonMapper;
        this.dueRuns = dueRuns;
        this.secrets = secrets;
    }

    @BeforeEach
    void startTheBusinessAndListenForAnswers() throws IOException {
        business = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        business.setExecutor(Executors.newCachedThreadPool());
        business.createContext("/orders", this::answer);
        business.start();
        answers = new Queue("test.message.send." + UUID.randomUUID(), false, true, false);
        rabbitAdmin.declareQueue(answers);
        rabbitAdmin.declareBinding(BindingBuilder.bind(answers).to(new TopicExchange(MessagingConfig.EVENTS_EXCHANGE)).with(MessageSend.ROUTING_KEY));
    }

    @AfterEach
    void stopTheBusiness() {
        release.countDown();
        business.stop(0);
        rabbitAdmin.deleteQueue(answers.getName());
    }

    @Test
    void sendsTheContactAndWhatTheRunKeptToTheBusiness() throws InterruptedException {
        publishAndWait(orderBot(ordersUrl()));
        receive(text("hi"));
        Call call = nextCall();
        assertThat(call.method()).isEqualTo("POST");
        assertThat(call.headers().getFirst("Content-Type")).isEqualTo("application/json");
        assertThat(call.headers().getFirst("User-Agent")).isEqualTo("Hatch-Webhooks/1");
        assertThat(call.headers().getFirst("X-Hatch-Delivery")).isNotBlank();
        JsonNode body = jsonMapper.readTree(call.body());
        assertThat(body.at("/bot/name").asString()).isEqualTo("Order Bot");
        assertThat(body.at("/step").asString()).isEqualTo("w1");
        assertThat(body.at("/contact/name").asString()).isEqualTo("Sam");
        assertThat(body.at("/contact/phone").asString()).isEqualTo("+" + SAM);
        assertThat(body.at("/variables/item").asString()).isEqualTo("sourdough");
    }

    @Test
    void carriesOnByWorkedWhenTheBusinessAnswersOk() {
        publishAndWait(orderBot(ordersUrl()));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Got it, your sourdough is on its way.");
        await().atMost(PATIENCE).until(() -> "COMPLETED".equals(runStatus()));
    }

    @Test
    void signsEachCallWithTheWorkspacesSecret() throws Exception {
        publishAndWait(orderBot(ordersUrl()));
        receive(text("hi"));
        Call call = nextCall();
        String expected = "sha256=" + HexFormat.of().formatHex(hmacSha256(workspaceSecret(), call.body()));
        assertThat(call.headers().getFirst("X-Hatch-Signature-256")).isEqualTo(expected);
    }

    @Test
    void keepsWhatTheBusinessAnswersForTheNextSteps() {
        answerBody = "{\"order\": {\"status\": \"ready\", \"items\": [{\"name\": \"rye\"}], \"total\": 12.5}}";
        List<Save> saves = List.of(new Save("order.status", "status"), new Save("order.items.0.name", "first"), new Save("order.total", "total"), new Save("order.missing", "missing"));
        publishAndWait(orderBot(ordersUrl(), saves, "Your order is {{vars.status}}: {{vars.first}} for {{vars.total}}.{{vars.missing}}"));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Your order is ready: rye for 12.5.");
    }

    @Test
    void keepsNothingFromAnAnswerThatIsntJson() {
        answerBody = "OK";
        publishAndWait(orderBot(ordersUrl(), List.of(new Save("order.status", "status")), "Got it ({{vars.status}})."));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Got it ().");
    }

    @Test
    void keepsNothingFromAnErrorAnswer() {
        answerStatus = 500;
        answerBody = "{\"order\": {\"status\": \"broken\"}}";
        publishAndWait(orderBot(ordersUrl(), List.of(new Save("order.status", "status")), "Got it."));
        receive(text("hi"));
        nextAnswer();
        assertThat(runVariables()).doesNotContain("broken");
    }

    @Test
    void carriesOnByDidntWorkWhenTheAnswerIsTooBig() {
        answerBody = "{\"padding\": \"" + "a".repeat(WebhookCalls.MAX_ANSWER_BYTES) + "\"}";
        publishAndWait(orderBot(ordersUrl()));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Sorry, we couldn't take that order.");
    }

    @Test
    void carriesOnByDidntWorkWhenTheBusinessAnswersAnError() {
        answerStatus = 500;
        publishAndWait(orderBot(ordersUrl()));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Sorry, we couldn't take that order.");
    }

    @Test
    void carriesOnByDidntWorkWithoutCallingAnAddressThatIsntPublic() {
        publishAndWait(orderBot("http://127.0.0.1:" + business.getAddress().getPort() + "/orders"));
        receive(text("hi"));
        assertThat(nextAnswer().text()).isEqualTo("Sorry, we couldn't take that order.");
        assertThat(calls).isEmpty();
    }

    @Test
    void carriesOnByDidntWorkAtTheDeadlineAndIgnoresALateAnswer(CapturedOutput output) throws InterruptedException {
        holdAnswer = true;
        publishAndWait(orderBot(ordersUrl()));
        receive(text("hi"));
        nextCall();
        deadlineHasPassed();
        dueRuns.wakeDueRuns();
        assertThat(nextAnswer().text()).isEqualTo("Sorry, we couldn't take that order.");
        release.countDown();
        await().atMost(PATIENCE).until(() -> output.getOut().contains("no longer waits on webhook step w1"));
        assertThat(answerCount()).isZero();
    }

    @Test
    void ignoresTheAnswerOnceTheTeamHasTakenTheChat(CapturedOutput output) throws InterruptedException {
        holdAnswer = true;
        publishAndWait(orderBot(ordersUrl()));
        receive(text("hi"));
        nextCall();
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, ConversationTakenOver.ROUTING_KEY, new ConversationTakenOver(UUID.randomUUID(), workspace, Instant.now(), PHONE_NUMBER_ID, SAM, "Ahmad"));
        await().atMost(PATIENCE).until(() -> "CANCELLED".equals(runStatus()));
        release.countDown();
        await().atMost(PATIENCE).until(() -> output.getOut().contains("no longer waits on webhook step w1"));
        assertThat(answerCount()).isZero();
    }

    @Test
    void startsNothingWhileTheCallIsOut(CapturedOutput output) throws InterruptedException {
        holdAnswer = true;
        publishAndWait(orderBot(ordersUrl()));
        receive(text("hi"));
        nextCall();
        MessageReceived again = text("hi");
        receive(again);
        await().atMost(PATIENCE).until(() -> output.getOut().contains("Message " + again.wamid() + " starts no flow"));
        assertThat(runCount()).isEqualTo(1);
    }

    private record Call(String method, Headers headers, String body) {
    }

    private void answer(HttpExchange exchange) throws IOException {
        calls.add(new Call(exchange.getRequestMethod(), exchange.getRequestHeaders(), new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
        if (holdAnswer) awaitRelease();
        byte[] body = answerBody.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(answerStatus, body.length == 0 ? -1 : body.length);
        exchange.getResponseBody().write(body);
        exchange.close();
    }

    private void awaitRelease() {
        try {
            release.await(PATIENCE.toSeconds(), TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            throw new IllegalStateException("The test's business was stopped while it held an answer", interrupted);
        }
    }

    private String ordersUrl() {
        return "http://localhost:" + business.getAddress().getPort() + "/orders";
    }

    private Call nextCall() throws InterruptedException {
        Call call = calls.poll(PATIENCE.toSeconds(), TimeUnit.SECONDS);
        assertThat(call).as("a call to the business's system").isNotNull();
        return call;
    }

    private MessageSend nextAnswer() {
        Message message = rabbit.receive(answers.getName(), PATIENCE.toMillis());
        assertThat(message).as("an answer on message.send").isNotNull();
        return jsonMapper.readValue(message.getBody(), MessageSend.class);
    }

    private long answerCount() {
        return rabbitAdmin.getQueueInfo(answers.getName()).getMessageCount();
    }

    private void receive(MessageReceived message) {
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageReceived.ROUTING_KEY, message);
    }

    private void publishAndWait(FlowDefinition definition) {
        UUID flowId = UUID.randomUUID();
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, FlowPublished.ROUTING_KEY, new FlowPublished(UUID.randomUUID(), workspace, Instant.now(), flowId, 1, "Order Bot", definition));
        await().atMost(PATIENCE).until(() -> jdbc.queryForObject("SELECT count(*) FROM flow_versions WHERE flow_id = ?", Integer.class, flowId) == 1);
    }

    private void deadlineHasPassed() {
        jdbc.update("UPDATE flow_runs SET wake_at = now() - interval '1 second' WHERE workspace_id = ?", workspace);
    }

    private String runStatus() {
        return jdbc.queryForObject("SELECT max(status) FROM flow_runs WHERE workspace_id = ?", String.class, workspace);
    }

    private String runVariables() {
        return jdbc.queryForObject("SELECT max(variables::text) FROM flow_runs WHERE workspace_id = ?", String.class, workspace);
    }

    private String workspaceSecret() {
        AtomicReference<String> secret = new AtomicReference<>();
        WorkspaceScope.run(workspace, () -> secret.set(secrets.current().secret()));
        return secret.get();
    }

    // Worked out here, the way a business would, rather than with the engine's own code
    private static byte[] hmacSha256(String secret, String body) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
    }

    private int runCount() {
        return jdbc.queryForObject("SELECT count(*) FROM flow_runs WHERE workspace_id = ?", Integer.class, workspace);
    }

    private MessageReceived text(String text) {
        return new MessageReceived(UUID.randomUUID(), workspace, Instant.now(), "wamid." + UUID.randomUUID(), PHONE_NUMBER_ID, SAM, "Sam", "text", text, Instant.now(), null);
    }

    // "hi" → keeps item = sourdough → calls the business, keeping what saves name → "Got it…" if it worked, "Sorry…" if it didn't
    private static FlowDefinition orderBot(String url) {
        return orderBot(url, List.of(), "Got it, your {{vars.item}} is on its way.");
    }

    private static FlowDefinition orderBot(String url, List<Save> saves, String whenItWorked) {
        TriggerNode trigger = new TriggerNode("trigger", new Position(80, 160), List.of(new Keyword("hi", Keyword.Match.EXACT)));
        SetVariableNode item = new SetVariableNode("v1", new Position(420, 160), "item", "sourdough");
        WebhookNode webhook = new WebhookNode("w1", new Position(760, 160), url, saves);
        SendMessageNode worked = new SendMessageNode("m1", new Position(1100, 60), whenItWorked);
        SendMessageNode failed = new SendMessageNode("m2", new Position(1100, 260), "Sorry, we couldn't take that order.");
        List<FlowEdge> edges = List.of(line("trigger", "next", "v1"), line("v1", "next", "w1"), line("w1", WebhookNode.WORKED, "m1"), line("w1", WebhookNode.DIDNT_WORK, "m2"));
        return new FlowDefinition(List.of(trigger, item, webhook, worked, failed), edges);
    }

    private static FlowEdge line(String from, String port, String to) {
        return new FlowEdge("e-" + from + "-" + port + "-" + to, from, port, to);
    }
}

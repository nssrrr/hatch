package com.hatch.platform.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.hatch.events.AccountConnected;
import com.hatch.events.FlowRunCompleted;
import com.hatch.events.MessageReceived;
import com.hatch.platform.TestcontainersConfiguration;
import com.hatch.platform.messaging.MessagingConfig;
import com.hatch.platform.tenancy.WorkspaceTenantResolver;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

// What account.connected, message.received and flow.run.completed add to the feed, with the events sent the way
// whatsapp-connector and flow-engine send them. Each test makes its own workspace, so counts and milestones never mix between tests.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ActivityEventsTests {

    private static final Duration PATIENCE = Duration.ofSeconds(10);

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final RabbitTemplate rabbit;

    ActivityEventsTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired RabbitTemplate rabbit) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.rabbit = rabbit;
    }

    @Test
    void showsAConnectedNumberWithNoOneAsTheActor() throws Exception {
        UUID workspaceId = newWorkspace();
        send(AccountConnected.ROUTING_KEY, new AccountConnected(UUID.randomUUID(), workspaceId, Instant.now(), "pn-1", "+1 555-010-0001", "Sunny Side Bakery"));
        String feed = feedOnceItHas(workspaceId, "NUMBER_CONNECTED");
        assertThat((String) JsonPath.read(feed, "$[1].details.number")).isEqualTo("+1 555-010-0001");
        assertThat((String) JsonPath.read(feed, "$[1].details.businessName")).isEqualTo("Sunny Side Bakery");
        assertThat((Object) JsonPath.read(feed, "$[1].actor")).isNull();
    }

    @Test
    void showsTheFirstCustomerMessageWithWhoSentIt() throws Exception {
        UUID workspaceId = newWorkspace();
        send(MessageReceived.ROUTING_KEY, message(workspaceId, "Maya"));
        String feed = feedOnceItHas(workspaceId, "FIRST_MESSAGE");
        assertThat((String) JsonPath.read(feed, "$[1].details.contactName")).isEqualTo("Maya");
    }

    @Test
    void marksTheTenthMessage() throws Exception {
        UUID workspaceId = newWorkspace();
        for (int sent = 0; sent < 10; sent++) send(MessageReceived.ROUTING_KEY, message(workspaceId, "Maya"));
        String feed = feedOnceItHas(workspaceId, "MESSAGES_MILESTONE");
        assertThat((Integer) JsonPath.read(feed, "$[0].details.count")).isEqualTo(10);
        assertThat((List<String>) JsonPath.read(feed, "$[*].kind")).containsExactly("MESSAGES_MILESTONE", "BADGE_EARNED", "FIRST_MESSAGE");
    }

    @Test
    void countsAMessageDeliveredTwiceOnce() throws Exception {
        UUID workspaceId = newWorkspace();
        MessageReceived twice = message(workspaceId, "Maya");
        send(MessageReceived.ROUTING_KEY, twice);
        send(MessageReceived.ROUTING_KEY, twice);
        send(MessageReceived.ROUTING_KEY, message(workspaceId, "Robin"));
        await().atMost(PATIENCE).until(() -> messagesCountedIn(workspaceId) == 2);
        assertThat((List<String>) JsonPath.read(feedOf(workspaceId), "$[*].kind")).containsExactly("BADGE_EARNED", "FIRST_MESSAGE");
    }

    @Test
    void marksABotsTenthFinishedChat() throws Exception {
        UUID workspaceId = newWorkspace();
        String flowId = hatchBot(workspaceId, "Preorder Bot");
        for (int finished = 0; finished < 10; finished++) send(FlowRunCompleted.ROUTING_KEY, completedRun(workspaceId, flowId));
        String feed = feedOnceItHas(workspaceId, "RUNS_MILESTONE");
        assertThat((String) JsonPath.read(feed, "$[0].flow.name")).isEqualTo("Preorder Bot");
        assertThat((Integer) JsonPath.read(feed, "$[0].details.count")).isEqualTo(10);
        assertThat((List<String>) JsonPath.read(feed, "$[*].kind")).containsExactly("RUNS_MILESTONE", "BADGE_EARNED");
    }

    @Test
    void countsAFinishedChatDeliveredTwiceOnce() throws Exception {
        UUID workspaceId = newWorkspace();
        String flowId = hatchBot(workspaceId, "Preorder Bot");
        FlowRunCompleted twice = completedRun(workspaceId, flowId);
        send(FlowRunCompleted.ROUTING_KEY, twice);
        send(FlowRunCompleted.ROUTING_KEY, twice);
        send(FlowRunCompleted.ROUTING_KEY, completedRun(workspaceId, flowId));
        await().atMost(PATIENCE).until(() -> runsCountedFor(flowId) == 2);
        assertThat(jdbc.queryForObject("SELECT sum(runs_completed) FROM activity_counts WHERE workspace_id = ?", Integer.class, workspaceId)).isEqualTo(2);
    }

    // The two arrive on separate listener threads and change the same day's row, so neither may overwrite the other
    @Test
    void countsMessagesAndFinishedChatsThatArriveTogether() throws Exception {
        UUID workspaceId = newWorkspace();
        String flowId = hatchBot(workspaceId, "Greeting Bot");
        for (int sent = 0; sent < 30; sent++) {
            send(MessageReceived.ROUTING_KEY, message(workspaceId, "Maya"));
            send(FlowRunCompleted.ROUTING_KEY, completedRun(workspaceId, flowId));
        }
        await().atMost(PATIENCE).until(() -> runsCountedFor(flowId) == 30);
        await().atMost(PATIENCE).until(() -> dayTotals(workspaceId).equals("30/30"));
    }

    @Test
    void picksTheMilestonesAlongTheWay() {
        List<Long> milestones = List.of(10L, 50L, 100L, 500L, 1000L, 3000L);
        List<Long> others = List.of(1L, 11L, 99L, 999L, 1500L);
        assertThat(milestones).allMatch(ActivityEvents::isMilestone);
        assertThat(others).noneMatch(ActivityEvents::isMilestone);
    }

    private static MessageReceived message(UUID workspaceId, String contactName) {
        Instant now = Instant.now();
        return new MessageReceived(UUID.randomUUID(), workspaceId, now, "wamid." + UUID.randomUUID(), "pn-1", "15550101", contactName, "text", "hi", now, null);
    }

    private static FlowRunCompleted completedRun(UUID workspaceId, String flowId) {
        return new FlowRunCompleted(UUID.randomUUID(), workspaceId, Instant.now(), UUID.fromString(flowId), 1, UUID.randomUUID());
    }

    private String hatchBot(UUID workspaceId, String name) throws Exception {
        MockHttpServletRequestBuilder hatch = post("/api/flows").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString());
        hatch.contentType(MediaType.APPLICATION_JSON).content("{\"name\": \"" + name + "\"}");
        MockHttpServletResponse response = mockMvc.perform(hatch).andReturn().getResponse();
        String body = response.getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String dayTotals(UUID workspaceId) {
        return jdbc.queryForObject("SELECT coalesce(sum(messages_received), 0) || '/' || coalesce(sum(runs_completed), 0) FROM activity_counts WHERE workspace_id = ?", String.class, workspaceId);
    }

    private int runsCountedFor(String flowId) {
        return jdbc.queryForObject("SELECT coalesce(sum(runs_completed), 0) FROM flow_run_counts WHERE flow_id = ?::uuid", Integer.class, flowId);
    }

    private void send(String routingKey, Object event) {
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, routingKey, event);
    }

    private String feedOnceItHas(UUID workspaceId, String kind) throws Exception {
        await().atMost(PATIENCE).until(() -> feedOf(workspaceId).contains(kind));
        return feedOf(workspaceId);
    }

    private String feedOf(UUID workspaceId) throws Exception {
        MockHttpServletRequestBuilder feed = get("/api/activity").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString());
        MockHttpServletResponse response = mockMvc.perform(feed).andReturn().getResponse();
        return response.getContentAsString();
    }

    private int messagesCountedIn(UUID workspaceId) {
        return jdbc.queryForObject("SELECT coalesce(sum(messages_received), 0) FROM activity_counts WHERE workspace_id = ?", Integer.class, workspaceId);
    }

    private UUID newWorkspace() {
        UUID workspaceId = UUID.randomUUID();
        jdbc.update("INSERT INTO workspaces (id, name, created_at) VALUES (?, ?, now())", workspaceId, "Test workspace");
        return workspaceId;
    }
}

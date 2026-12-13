package com.hatch.platform.progress;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.hatch.events.AccountConnected;
import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// The badges and the checklist, earned through events sent the way whatsapp-connector and inbox-service send them.
// Publishing's badge is covered in ActivityFeedTests. Each test makes its own workspace.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ProgressTests {

    private static final Duration PATIENCE = Duration.ofSeconds(10);

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final RabbitTemplate rabbit;

    ProgressTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired RabbitTemplate rabbit) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.rabbit = rabbit;
    }

    @Test
    void listsEveryBadgeAsStillToEarnInANewWorkspace() throws Exception {
        String progress = progressOf(newWorkspace());
        assertThat((List<String>) JsonPath.read(progress, "$.badges[*].badge")).containsExactly("NUMBER_CONNECTED", "FIRST_BOT_LIVE", "FIRST_MESSAGE", "FIRST_INBOX_REPLY", "FIRST_TEMPLATE_SENT", "FIRST_BOT_CHAT", "HUNDRED_MESSAGES");
        assertThat((List<Object>) JsonPath.read(progress, "$.badges[*].earnedAt")).containsOnlyNulls();
        assertThat((List<Boolean>) JsonPath.read(progress, "$.checklist[*].done")).containsOnly(false);
    }

    @Test
    void ticksTheChecklistForAConnectedNumberAndAFirstMessage() throws Exception {
        UUID workspaceId = newWorkspace();
        send(AccountConnected.ROUTING_KEY, new AccountConnected(UUID.randomUUID(), workspaceId, Instant.now(), "pn-1", "+1 555-010-0001", "Sunny Side Bakery"));
        send(MessageReceived.ROUTING_KEY, customerMessage(workspaceId));
        await().atMost(PATIENCE).until(() -> earned(workspaceId).size() == 2);
        String progress = progressOf(workspaceId);
        assertThat((List<String>) JsonPath.read(progress, "$.checklist[?(@.done == true)].step")).containsExactly("NUMBER_CONNECTED", "FIRST_MESSAGE");
    }

    @Test
    void aReplyFromTheInboxEarnsItsBadge() throws Exception {
        UUID workspaceId = newWorkspace();
        send(MessageSend.ROUTING_KEY, sent(workspaceId, "text", MessageSend.Sender.AGENT));
        await().atMost(PATIENCE).until(() -> earned(workspaceId).contains("FIRST_INBOX_REPLY"));
    }

    @Test
    void aTemplateFromTheInboxEarnsItsBadge() throws Exception {
        UUID workspaceId = newWorkspace();
        send(MessageSend.ROUTING_KEY, sent(workspaceId, "template", MessageSend.Sender.AGENT));
        await().atMost(PATIENCE).until(() -> earned(workspaceId).contains("FIRST_TEMPLATE_SENT"));
    }

    // The template is sent last, so once its badge is in, the bot's message has been handled too
    @Test
    void aBotsMessageEarnsNothing() throws Exception {
        UUID workspaceId = newWorkspace();
        send(MessageSend.ROUTING_KEY, sent(workspaceId, "text", MessageSend.Sender.BOT));
        send(MessageSend.ROUTING_KEY, sent(workspaceId, "template", MessageSend.Sender.AGENT));
        await().atMost(PATIENCE).until(() -> earned(workspaceId).contains("FIRST_TEMPLATE_SENT"));
        assertThat(earned(workspaceId)).containsExactly("FIRST_TEMPLATE_SENT");
    }

    @Test
    void earnsABadgeOnceAndTellsTheFeedOnce() throws Exception {
        UUID workspaceId = newWorkspace();
        send(MessageSend.ROUTING_KEY, sent(workspaceId, "text", MessageSend.Sender.AGENT));
        send(MessageSend.ROUTING_KEY, sent(workspaceId, "text", MessageSend.Sender.AGENT));
        send(MessageSend.ROUTING_KEY, sent(workspaceId, "template", MessageSend.Sender.AGENT));
        await().atMost(PATIENCE).until(() -> earned(workspaceId).size() == 2);
        Integer badgeItems = jdbc.queryForObject("SELECT count(*) FROM activity_items WHERE workspace_id = ? AND kind = 'BADGE_EARNED'", Integer.class, workspaceId);
        assertThat(badgeItems).isEqualTo(2);
    }

    @Test
    void keepsAnotherWorkspacesBadgesOut() throws Exception {
        UUID robins = newWorkspace();
        UUID mayas = newWorkspace();
        send(MessageSend.ROUTING_KEY, sent(robins, "text", MessageSend.Sender.AGENT));
        await().atMost(PATIENCE).until(() -> earned(robins).contains("FIRST_INBOX_REPLY"));
        assertThat((List<Object>) JsonPath.read(progressOf(mayas), "$.badges[*].earnedAt")).containsOnlyNulls();
    }

    private static MessageReceived customerMessage(UUID workspaceId) {
        Instant now = Instant.now();
        return new MessageReceived(UUID.randomUUID(), workspaceId, now, "wamid." + UUID.randomUUID(), "pn-1", "15550101", "Maya", "text", "hi", now, null);
    }

    private static MessageSend sent(UUID workspaceId, String type, MessageSend.Sender sender) {
        return new MessageSend(UUID.randomUUID(), workspaceId, Instant.now(), UUID.randomUUID(), "pn-1", "15550101", type, "Hello", sender, null, null);
    }

    private void send(String routingKey, Object event) {
        rabbit.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, routingKey, event);
    }

    private List<String> earned(UUID workspaceId) {
        return jdbc.queryForList("SELECT badge FROM badges WHERE workspace_id = ? ORDER BY badge", String.class, workspaceId);
    }

    private String progressOf(UUID workspaceId) throws Exception {
        MockHttpServletRequestBuilder progress = get("/api/progress").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString());
        MockHttpServletResponse response = mockMvc.perform(progress).andReturn().getResponse();
        return response.getContentAsString();
    }

    private UUID newWorkspace() {
        UUID workspaceId = UUID.randomUUID();
        jdbc.update("INSERT INTO workspaces (id, name, created_at) VALUES (?, ?, now())", workspaceId, "Test workspace");
        return workspaceId;
    }
}

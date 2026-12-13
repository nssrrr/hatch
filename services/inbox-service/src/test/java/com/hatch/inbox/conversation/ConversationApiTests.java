package com.hatch.inbox.conversation;

import static org.hamcrest.Matchers.contains;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.events.MessageReceived;
import com.hatch.inbox.TestcontainersConfiguration;
import com.hatch.inbox.tenancy.WorkspaceScope;
import com.hatch.inbox.tenancy.WorkspaceTenantResolver;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Messages go in the way the listener stores them (IncomingMessageService inside a WorkspaceScope), and come out through
// the API with the workspace header the gateway sends. Each test uses a new workspace, so tests never see each other's data.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ConversationApiTests {

    private static final String PHONE_NUMBER_ID = "109876543210001";
    private static final String SAM = "15550002222";
    private static final String LINA = "4915112345678";
    private static final Instant NOON = Instant.parse("2026-12-06T12:00:00Z");

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final IncomingMessageService incomingMessages;

    ConversationApiTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired IncomingMessageService incomingMessages) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.incomingMessages = incomingMessages;
    }

    @Test
    void listsConversationsWithTheNewestFirst() throws Exception {
        UUID ours = UUID.randomUUID();
        store(ours, textFrom(SAM, "Hi", NOON));
        store(ours, textFrom(LINA, "Hello", NOON.plusSeconds(60)));
        listConversations(ours).andExpect(status().isOk()).andExpect(jsonPath("$[*].contactWaId").value(contains(LINA, SAM)));
    }

    @Test
    void previewsTheNewestMessageEvenWhenItArrivedFirst() throws Exception {
        UUID ours = UUID.randomUUID();
        store(ours, textFrom(SAM, "Second", NOON.plusSeconds(60)));
        store(ours, textFrom(SAM, "First", NOON));
        listConversations(ours).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].lastMessage.text").value("Second"));
    }

    @Test
    void showsWhoWroteAndToWhichNumber() throws Exception {
        UUID ours = UUID.randomUUID();
        store(ours, textFrom(SAM, "Hi", NOON));
        listConversations(ours).andExpect(jsonPath("$[0].contactName").value("Sam")).andExpect(jsonPath("$[0].phoneNumberId").value(PHONE_NUMBER_ID));
    }

    @Test
    void saysWhenTheReplyWindowCloses() throws Exception {
        UUID ours = UUID.randomUUID();
        store(ours, textFrom(SAM, "Hi", NOON));
        listConversations(ours).andExpect(jsonPath("$[0].replyWindowClosesAt").value("2026-12-07T12:00:00Z"));
    }

    @Test
    void listsAConversationsMessagesOldestFirst() throws Exception {
        UUID ours = UUID.randomUUID();
        store(ours, textFrom(SAM, "Second", NOON.plusSeconds(60)));
        store(ours, textFrom(SAM, "First", NOON));
        listMessages(ours, conversationOf(ours, SAM)).andExpect(status().isOk()).andExpect(jsonPath("$[*].text").value(contains("First", "Second")));
    }

    @Test
    void ordersMessagesSentInTheSameSecondByArrival() throws Exception {
        UUID ours = UUID.randomUUID();
        store(ours, textFrom(SAM, "One", NOON));
        store(ours, textFrom(SAM, "Two", NOON));
        store(ours, textFrom(SAM, "Three", NOON));
        listMessages(ours, conversationOf(ours, SAM)).andExpect(jsonPath("$[*].text").value(contains("One", "Two", "Three")));
    }

    @Test
    void answersTheNewestPageOldestFirst() throws Exception {
        UUID ours = UUID.randomUUID();
        storeThree(ours, NOON, NOON.plusSeconds(60), NOON.plusSeconds(120));
        listMessages(ours, conversationOf(ours, SAM), "?limit=2").andExpect(status().isOk()).andExpect(jsonPath("$[*].text").value(contains("Two", "Three")));
    }

    @Test
    void answersThePageJustBeforeAMessage() throws Exception {
        UUID ours = UUID.randomUUID();
        storeThree(ours, NOON, NOON.plusSeconds(60), NOON.plusSeconds(120));
        listMessages(ours, conversationOf(ours, SAM), "?limit=1&before=" + messageId(ours, "Three")).andExpect(jsonPath("$[*].text").value(contains("Two")));
    }

    @Test
    void pagesThroughMessagesSentInTheSameSecond() throws Exception {
        UUID ours = UUID.randomUUID();
        storeThree(ours, NOON, NOON, NOON);
        listMessages(ours, conversationOf(ours, SAM), "?limit=5&before=" + messageId(ours, "Three")).andExpect(jsonPath("$[*].text").value(contains("One", "Two")));
    }

    @Test
    void answersFiftyMessagesWhenNoLimitIsGiven() throws Exception {
        UUID ours = UUID.randomUUID();
        for (int second = 0; second < 51; second++) store(ours, textFrom(SAM, "Message " + second, NOON.plusSeconds(second)));
        listMessages(ours, conversationOf(ours, SAM)).andExpect(jsonPath("$.length()").value(50)).andExpect(jsonPath("$[0].text").value("Message 1"));
    }

    @Test
    void refusesALimitAboveTheMaximum() throws Exception {
        UUID ours = UUID.randomUUID();
        store(ours, textFrom(SAM, "Hi", NOON));
        listMessages(ours, conversationOf(ours, SAM), "?limit=101").andExpect(status().isBadRequest());
    }

    @Test
    void answersNotFoundForABeforeFromAnotherConversation() throws Exception {
        UUID ours = UUID.randomUUID();
        store(ours, textFrom(SAM, "From Sam", NOON));
        store(ours, textFrom(LINA, "From Lina", NOON));
        listMessages(ours, conversationOf(ours, SAM), "?before=" + messageId(ours, "From Lina")).andExpect(status().isNotFound());
    }

    @Test
    void sendsANonTextMessageWithItsTypeAndNoText() throws Exception {
        UUID ours = UUID.randomUUID();
        store(ours, new MessageReceived(UUID.randomUUID(), ours, Instant.now(), newWamid(), PHONE_NUMBER_ID, SAM, "Sam", "image", null, NOON, null));
        listMessages(ours, conversationOf(ours, SAM)).andExpect(jsonPath("$[0].type").value("image")).andExpect(jsonPath("$[0].text").doesNotExist());
    }

    @Test
    void showsAWorkspaceNoOtherWorkspacesConversations() throws Exception {
        store(UUID.randomUUID(), textFrom(SAM, "Hi", NOON));
        listConversations(UUID.randomUUID()).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void answersNotFoundForAnotherWorkspacesConversation() throws Exception {
        UUID theirs = UUID.randomUUID();
        store(theirs, textFrom(SAM, "Hi", NOON));
        listMessages(UUID.randomUUID(), conversationOf(theirs, SAM)).andExpect(status().isNotFound());
    }

    @Test
    void refusesARequestWithoutAToken() throws Exception {
        mockMvc.perform(get("/api/inbox/conversations")).andExpect(status().isUnauthorized());
    }

    // Like MessageReceivedListener: the event's own workspace, which also says whose browsers to tell
    private void store(UUID workspaceId, MessageReceived event) {
        MessageReceived inWorkspace = new MessageReceived(event.eventId(), workspaceId, event.occurredAt(), event.wamid(), event.phoneNumberId(), event.contactWaId(), event.contactName(), event.type(), event.text(), event.sentAt(), null);
        WorkspaceScope.run(workspaceId, () -> incomingMessages.store(inWorkspace));
    }

    private ResultActions listConversations(UUID workspaceId) throws Exception {
        return mockMvc.perform(get("/api/inbox/conversations").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId));
    }

    private ResultActions listMessages(UUID workspaceId, UUID conversationId) throws Exception {
        return mockMvc.perform(get("/api/inbox/conversations/{id}/messages", conversationId).with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId));
    }

    private ResultActions listMessages(UUID workspaceId, UUID conversationId, String query) throws Exception {
        return mockMvc.perform(get("/api/inbox/conversations/{id}/messages" + query, conversationId).with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId));
    }

    private void storeThree(UUID workspaceId, Instant first, Instant second, Instant third) {
        store(workspaceId, textFrom(SAM, "One", first));
        store(workspaceId, textFrom(SAM, "Two", second));
        store(workspaceId, textFrom(SAM, "Three", third));
    }

    private UUID messageId(UUID workspaceId, String text) {
        return jdbc.queryForObject("SELECT id FROM messages WHERE workspace_id = ? AND text = ?", UUID.class, workspaceId, text);
    }

    private UUID conversationOf(UUID workspaceId, String waId) {
        return jdbc.queryForObject("SELECT v.id FROM conversations v JOIN contacts c ON c.id = v.contact_id WHERE c.workspace_id = ? AND c.wa_id = ?", UUID.class, workspaceId, waId);
    }

    private static MessageReceived textFrom(String waId, String text, Instant sentAt) {
        return new MessageReceived(UUID.randomUUID(), null, Instant.now(), newWamid(), PHONE_NUMBER_ID, waId, "Sam", "text", text, sentAt, null);
    }

    private static String newWamid() {
        return "wamid.TEST" + UUID.randomUUID();
    }
}

package com.hatch.platform.flow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.events.FlowPublished;
import com.hatch.events.FlowUnpublished;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.platform.TestcontainersConfiguration;
import com.hatch.platform.messaging.MessagingConfig;
import com.hatch.platform.tenancy.WorkspaceTenantResolver;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

// Publishing and turning off through the API, with the events read off RabbitMQ the way flow-engine gets them.
// Each test makes its own workspaces, so keywords and bots never clash between tests.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FlowPublishTests {

    private static final long PATIENCE_MILLIS = 5000;
    private static final String PUBLISHER = "keycloak-user-1";

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final AmqpAdmin rabbitAdmin;
    private final RabbitTemplate rabbit;
    private final JsonMapper jsonMapper;

    FlowPublishTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired AmqpAdmin rabbitAdmin, @Autowired RabbitTemplate rabbit, @Autowired JsonMapper jsonMapper) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.rabbitAdmin = rabbitAdmin;
        this.rabbit = rabbit;
        this.jsonMapper = jsonMapper;
    }

    @Test
    void publishesAReadyBotAsVersion1AndAnnouncesIt() throws Exception {
        Queue published = listenFor(FlowPublished.ROUTING_KEY);
        UUID ours = newWorkspace();
        String flowId = draftBot(ours, "Welcome Bot", "hi", "Hi {{contact.name}}!");
        publish(ours, flowId).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1));
        FlowPublished event = nextEvent(published, FlowPublished.class);
        assertThat(event.workspaceId()).isEqualTo(ours);
        assertThat(event.flowId()).hasToString(flowId);
        assertThat(event.version()).isEqualTo(1);
        assertThat(event.name()).isEqualTo("Welcome Bot");
        assertThat(event.definition().nodes().get(1)).isInstanceOf(SendMessageNode.class);
    }

    @Test
    void showsAPublishedBotAsLive() throws Exception {
        UUID ours = newWorkspace();
        String flowId = draftBot(ours, "Welcome Bot", "hi", "Hi!");
        publish(ours, flowId).andExpect(status().isOk());
        mockMvc.perform(inWorkspace(ours, get("/api/flows/" + flowId))).andExpect(jsonPath("$.liveVersion").value(1));
        mockMvc.perform(inWorkspace(ours, get("/api/flows"))).andExpect(jsonPath("$[0].live").value(true));
        assertThat(jdbc.queryForObject("SELECT published_by FROM flow_versions WHERE flow_id = ?::uuid", String.class, flowId)).isEqualTo(PUBLISHER);
    }

    @Test
    void publishingAgainMakesTheNextVersion() throws Exception {
        UUID ours = newWorkspace();
        String flowId = draftBot(ours, "Welcome Bot", "hi", "Hi!");
        publish(ours, flowId).andExpect(jsonPath("$.version").value(1));
        unpublish(ours, flowId);
        publish(ours, flowId).andExpect(jsonPath("$.version").value(2));
    }

    @Test
    void refusesABotWithProblemsAndSaysWhichStep() throws Exception {
        UUID ours = newWorkspace();
        String flowId = draftBot(ours, "Welcome Bot", "hi", "  ");
        ResultActions refused = publish(ours, flowId);
        refused.andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Your bot isn't ready to go live yet."));
        refused.andExpect(jsonPath("$.problems[0].nodeId").value("m1")).andExpect(jsonPath("$.problems[0].message").value("Type the message this step sends."));
        mockMvc.perform(inWorkspace(ours, get("/api/flows/" + flowId))).andExpect(jsonPath("$.liveVersion").isEmpty());
    }

    @Test
    void refusesAKeywordAnotherLiveBotStartsWith() throws Exception {
        UUID ours = newWorkspace();
        String welcome = draftBot(ours, "Welcome Bot", "hi", "Hi!");
        String other = draftBot(ours, "Other Bot", "HI", "Hello!");
        publish(ours, welcome).andExpect(status().isOk());
        publish(ours, other).andExpect(status().isBadRequest()).andExpect(jsonPath("$.problems[0].message").value("'HI' already starts Welcome Bot."));
        unpublish(ours, welcome);
        publish(ours, other).andExpect(status().isOk());
    }

    @Test
    void ignoresKeywordsOfAnotherWorkspacesBots() throws Exception {
        UUID ours = newWorkspace();
        UUID theirs = newWorkspace();
        publish(theirs, draftBot(theirs, "Their Bot", "hi", "Hi!")).andExpect(status().isOk());
        publish(ours, draftBot(ours, "Our Bot", "hi", "Hi!")).andExpect(status().isOk());
    }

    @Test
    void turningOffAnnouncesTheVersionThatWasLive() throws Exception {
        Queue unpublished = listenFor(FlowUnpublished.ROUTING_KEY);
        UUID ours = newWorkspace();
        String flowId = draftBot(ours, "Welcome Bot", "hi", "Hi!");
        publish(ours, flowId).andExpect(status().isOk());
        unpublish(ours, flowId).andExpect(status().isNoContent());
        FlowUnpublished event = nextEvent(unpublished, FlowUnpublished.class);
        assertThat(event.flowId()).hasToString(flowId);
        assertThat(event.version()).isEqualTo(1);
        mockMvc.perform(inWorkspace(ours, get("/api/flows/" + flowId))).andExpect(jsonPath("$.liveVersion").isEmpty());
    }

    @Test
    void turningOffABotThatIsOffDoesNothing() throws Exception {
        UUID ours = newWorkspace();
        String flowId = draftBot(ours, "Welcome Bot", "hi", "Hi!");
        unpublish(ours, flowId).andExpect(status().isNoContent());
    }

    @Test
    void hidesAnotherWorkspacesBotFromPublishing() throws Exception {
        UUID ours = newWorkspace();
        UUID theirs = newWorkspace();
        String flowId = draftBot(ours, "Welcome Bot", "hi", "Hi!");
        publish(theirs, flowId).andExpect(status().isNotFound());
        unpublish(theirs, flowId).andExpect(status().isNotFound());
    }

    private String draftBot(UUID workspaceId, String name, String keyword, String text) throws Exception {
        String body = mockMvc.perform(inWorkspace(workspaceId, post("/api/flows")).content("{\"name\": \"" + name + "\"}")).andReturn().getResponse().getContentAsString();
        String flowId = JsonPath.read(body, "$.id");
        mockMvc.perform(inWorkspace(workspaceId, put("/api/flows/" + flowId)).content(draft(name, keyword, text))).andExpect(status().isOk());
        return flowId;
    }

    private static String draft(String name, String keyword, String text) {
        return """
                {"name": "%s", "definition": {
                  "nodes": [
                    {"id": "trigger", "type": "trigger", "position": {"x": 80, "y": 160}, "keywords": [{"text": "%s", "match": "EXACT"}]},
                    {"id": "m1", "type": "sendMessage", "position": {"x": 420, "y": 160}, "text": "%s"}
                  ],
                  "edges": [{"id": "e1", "from": "trigger", "port": "next", "to": "m1"}]
                }}""".formatted(name, keyword, text);
    }

    private ResultActions publish(UUID workspaceId, String flowId) throws Exception {
        return mockMvc.perform(inWorkspace(workspaceId, post("/api/flows/" + flowId + "/publish")));
    }

    private ResultActions unpublish(UUID workspaceId, String flowId) throws Exception {
        return mockMvc.perform(inWorkspace(workspaceId, post("/api/flows/" + flowId + "/unpublish")));
    }

    // Exclusive but not auto-delete: receive() unsubscribes after each message, which would delete an auto-delete queue
    private Queue listenFor(String routingKey) {
        Queue queue = new Queue("test." + routingKey + "." + UUID.randomUUID(), false, true, false);
        rabbitAdmin.declareQueue(queue);
        rabbitAdmin.declareBinding(BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EVENTS_EXCHANGE)).with(routingKey));
        return queue;
    }

    private <T> T nextEvent(Queue queue, Class<T> type) {
        Message message = rabbit.receive(queue.getName(), PATIENCE_MILLIS);
        assertThat(message).as("an event on " + queue.getName()).isNotNull();
        return jsonMapper.readValue(message.getBody(), type);
    }

    private UUID newWorkspace() {
        UUID workspaceId = UUID.randomUUID();
        jdbc.update("INSERT INTO workspaces (id, name, created_at) VALUES (?, ?, now())", workspaceId, "Test workspace");
        return workspaceId;
    }

    private static MockHttpServletRequestBuilder inWorkspace(UUID workspaceId, MockHttpServletRequestBuilder request) {
        return request.with(jwt().jwt(token -> token.subject(PUBLISHER))).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString()).contentType(MediaType.APPLICATION_JSON);
    }
}

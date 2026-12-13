package com.hatch.platform.activity;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.platform.TestcontainersConfiguration;
import com.hatch.platform.tenancy.WorkspaceTenantResolver;
import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// The dashboard's feed through the API: what publishing and turning off a bot leave on it. Each test makes its own
// workspace and member, so feeds never mix between tests.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ActivityFeedTests {

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;

    ActivityFeedTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
    }

    @Test
    void showsAPublishWithWhoDidItAndTheVersion() throws Exception {
        Member robin = newMember("Robin Fields");
        String flowId = draftBot(robin, "Welcome Bot", "Welcome Bot");
        publish(robin, flowId).andExpect(status().isOk());
        ResultActions feed = feedOf(robin);
        feed.andExpect(jsonPath("$[1].kind").value("FLOW_PUBLISHED"));
        feed.andExpect(jsonPath("$[1].actor.name").value("Robin Fields"));
        feed.andExpect(jsonPath("$[1].flow.id").value(flowId));
        feed.andExpect(jsonPath("$[1].flow.name").value("Welcome Bot"));
        feed.andExpect(jsonPath("$[1].details.version").value(1));
    }

    @Test
    void showsTurningOffNewestFirst() throws Exception {
        Member robin = newMember("Robin Fields");
        String flowId = draftBot(robin, "Welcome Bot", "Welcome Bot");
        publish(robin, flowId).andExpect(status().isOk());
        turnOff(robin, flowId).andExpect(status().isNoContent());
        ResultActions feed = feedOf(robin);
        feed.andExpect(jsonPath("$[0].kind").value("FLOW_TURNED_OFF"));
        feed.andExpect(jsonPath("$[0].details.version").value(1));
        feed.andExpect(jsonPath("$[2].kind").value("FLOW_PUBLISHED"));
    }

    @Test
    void showsTheFirstBotLiveBadgeAboveThePublishThatEarnedIt() throws Exception {
        Member robin = newMember("Robin Fields");
        publish(robin, draftBot(robin, "Welcome Bot", "Welcome Bot")).andExpect(status().isOk());
        ResultActions feed = feedOf(robin);
        feed.andExpect(jsonPath("$.length()").value(2));
        feed.andExpect(jsonPath("$[0].kind").value("BADGE_EARNED"));
        feed.andExpect(jsonPath("$[0].details.badge").value("FIRST_BOT_LIVE"));
        feed.andExpect(jsonPath("$[0].actor").doesNotExist());
    }

    @Test
    void showsTheBotsCurrentName() throws Exception {
        Member robin = newMember("Robin Fields");
        String flowId = draftBot(robin, "Welcome Bot", "Welcome Bot");
        publish(robin, flowId).andExpect(status().isOk());
        saveDraft(robin, flowId, "Hello Bot");
        feedOf(robin).andExpect(jsonPath("$[1].flow.name").value("Hello Bot"));
    }

    @Test
    void addsNothingWhenAPublishIsRefused() throws Exception {
        Member robin = newMember("Robin Fields");
        String flowId = draftBot(robin, "Welcome Bot", "");
        publish(robin, flowId).andExpect(status().isBadRequest());
        feedOf(robin).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void addsNothingWhenTurningOffABotThatIsOff() throws Exception {
        Member robin = newMember("Robin Fields");
        String flowId = draftBot(robin, "Welcome Bot", "Welcome Bot");
        turnOff(robin, flowId).andExpect(status().isNoContent());
        feedOf(robin).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void keepsAnotherWorkspacesActivityOut() throws Exception {
        Member robin = newMember("Robin Fields");
        Member maya = newMember("Maya Stone");
        publish(robin, draftBot(robin, "Welcome Bot", "Welcome Bot")).andExpect(status().isOk());
        feedOf(maya).andExpect(jsonPath("$.length()").value(0));
    }

    private record Member(UUID workspaceId, String keycloakId) {
    }

    private Member newMember(String name) {
        Member member = new Member(UUID.randomUUID(), "kc-" + UUID.randomUUID());
        jdbc.update("INSERT INTO workspaces (id, name, created_at) VALUES (?, ?, now())", member.workspaceId(), name + "'s workspace");
        jdbc.update("INSERT INTO users (id, keycloak_id, name, email, created_at) VALUES (?, ?, ?, ?, now())", UUID.randomUUID(), member.keycloakId(), name, member.keycloakId() + "@example.com");
        return member;
    }

    // The message's text goes in as given, so a blank one makes a bot that can't be published
    private String draftBot(Member member, String name, String text) throws Exception {
        MockHttpServletResponse created = mockMvc.perform(as(member, post("/api/flows")).content("{\"name\": \"" + name + "\"}")).andReturn().getResponse();
        String flowId = JsonPath.read(created.getContentAsString(), "$.id");
        mockMvc.perform(as(member, put("/api/flows/" + flowId)).content(draft(name, "hi-" + flowId, text))).andExpect(status().isOk());
        return flowId;
    }

    private void saveDraft(Member member, String flowId, String name) throws Exception {
        mockMvc.perform(as(member, put("/api/flows/" + flowId)).content(draft(name, "hi-" + flowId, "Hi!"))).andExpect(status().isOk());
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

    private ResultActions publish(Member member, String flowId) throws Exception {
        return mockMvc.perform(as(member, post("/api/flows/" + flowId + "/publish")));
    }

    private ResultActions turnOff(Member member, String flowId) throws Exception {
        return mockMvc.perform(as(member, post("/api/flows/" + flowId + "/unpublish")));
    }

    private ResultActions feedOf(Member member) throws Exception {
        return mockMvc.perform(as(member, get("/api/activity"))).andExpect(status().isOk());
    }

    private static MockHttpServletRequestBuilder as(Member member, MockHttpServletRequestBuilder request) {
        return request.with(jwt().jwt(token -> token.subject(member.keycloakId()))).header(WorkspaceTenantResolver.WORKSPACE_HEADER, member.workspaceId().toString()).contentType(MediaType.APPLICATION_JSON);
    }
}

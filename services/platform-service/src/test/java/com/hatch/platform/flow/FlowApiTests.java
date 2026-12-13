package com.hatch.platform.flow;

import static org.hamcrest.Matchers.contains;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// Through the API, with the workspace header the gateway sends. Each test makes its own workspaces, so tests never see each other's data.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FlowApiTests {

    private static final String WELCOME_DRAFT = """
            {"name": "Welcome Bot", "definition": {
              "nodes": [
                {"id": "trigger", "type": "trigger", "position": {"x": 80, "y": 160}, "keywords": [{"text": "hi", "match": "EXACT"}]},
                {"id": "n7f3k2", "type": "sendMessage", "position": {"x": 420, "y": 160}, "text": "Hi {{contact.name}}!"}
              ],
              "edges": [{"id": "e9q1x4", "from": "trigger", "port": "next", "to": "n7f3k2"}]
            }}""";

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;

    FlowApiTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
    }

    @Test
    void hatchesABotThatStartsWithATrigger() throws Exception {
        UUID ours = newWorkspace();
        ResultActions hatched = mockMvc.perform(inWorkspace(ours, post("/api/flows")).content("{\"name\": \"  Welcome Bot  \"}"));
        hatched.andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("Welcome Bot")).andExpect(jsonPath("$.liveVersion").isEmpty());
        hatched.andExpect(jsonPath("$.definition.nodes.length()").value(1)).andExpect(jsonPath("$.definition.nodes[0].type").value("trigger")).andExpect(jsonPath("$.definition.edges.length()").value(0));
    }

    @Test
    void savesTheDraftAndOpensItAgain() throws Exception {
        UUID ours = newWorkspace();
        String flowId = hatch(ours, "Draft");
        mockMvc.perform(inWorkspace(ours, put("/api/flows/" + flowId)).content(WELCOME_DRAFT)).andExpect(status().isOk());
        ResultActions opened = mockMvc.perform(inWorkspace(ours, get("/api/flows/" + flowId)));
        opened.andExpect(jsonPath("$.name").value("Welcome Bot")).andExpect(jsonPath("$.definition.nodes[0].keywords[0].match").value("EXACT"));
        opened.andExpect(jsonPath("$.definition.nodes[1].type").value("sendMessage")).andExpect(jsonPath("$.definition.nodes[1].text").value("Hi {{contact.name}}!"));
        opened.andExpect(jsonPath("$.definition.edges[0].port").value("next")).andExpect(jsonPath("$.definition.nodes[1].position.x").value(420.0));
    }

    @Test
    void savesAnAskQuestionWithTheNameOfItsAnswer() throws Exception {
        UUID ours = newWorkspace();
        String flowId = hatch(ours, "Draft");
        String withQuestion = WELCOME_DRAFT.replace("{\"id\": \"n7f3k2\", \"type\": \"sendMessage\", \"position\": {\"x\": 420, \"y\": 160}, \"text\": \"Hi {{contact.name}}!\"}", "{\"id\": \"n7f3k2\", \"type\": \"askQuestion\", \"position\": {\"x\": 420, \"y\": 160}, \"text\": \"What's your name?\", \"variable\": \"name\"}");
        mockMvc.perform(inWorkspace(ours, put("/api/flows/" + flowId)).content(withQuestion)).andExpect(status().isOk());
        ResultActions opened = mockMvc.perform(inWorkspace(ours, get("/api/flows/" + flowId)));
        opened.andExpect(jsonPath("$.definition.nodes[1].type").value("askQuestion")).andExpect(jsonPath("$.definition.nodes[1].text").value("What's your name?")).andExpect(jsonPath("$.definition.nodes[1].variable").value("name"));
    }

    // Saved before Send template could wait for a tap (011 slice 4), so without waitForTap, quickReplies or variable
    @Test
    void opensASendTemplateSavedBeforeItCouldWaitForATap() throws Exception {
        UUID ours = newWorkspace();
        String flowId = hatch(ours, "Draft");
        String withTemplate = WELCOME_DRAFT.replace("{\"id\": \"n7f3k2\", \"type\": \"sendMessage\", \"position\": {\"x\": 420, \"y\": 160}, \"text\": \"Hi {{contact.name}}!\"}", "{\"id\": \"n7f3k2\", \"type\": \"sendTemplate\", \"position\": {\"x\": 420, \"y\": 160}, \"templateName\": \"hello_world\", \"language\": \"en_US\", \"header\": null, \"body\": \"Welcome!\", \"headerValues\": [], \"bodyValues\": []}");
        mockMvc.perform(inWorkspace(ours, put("/api/flows/" + flowId)).content(withTemplate)).andExpect(status().isOk());
        ResultActions opened = mockMvc.perform(inWorkspace(ours, get("/api/flows/" + flowId))).andExpect(status().isOk());
        opened.andExpect(jsonPath("$.definition.nodes[1].type").value("sendTemplate")).andExpect(jsonPath("$.definition.nodes[1].waitForTap").value(false));
    }

    @Test
    void listsTheMostRecentlyEditedBotFirst() throws Exception {
        UUID ours = newWorkspace();
        String older = hatch(ours, "Older");
        hatch(ours, "Newer");
        mockMvc.perform(inWorkspace(ours, put("/api/flows/" + older)).content(WELCOME_DRAFT)).andExpect(status().isOk());
        mockMvc.perform(inWorkspace(ours, get("/api/flows"))).andExpect(jsonPath("$[*].name").value(contains("Welcome Bot", "Newer"))).andExpect(jsonPath("$[0].live").value(false));
    }

    @Test
    void hidesAnotherWorkspacesBots() throws Exception {
        UUID ours = newWorkspace();
        UUID theirs = newWorkspace();
        String flowId = hatch(ours, "Ours");
        mockMvc.perform(inWorkspace(theirs, get("/api/flows/" + flowId))).andExpect(status().isNotFound());
        mockMvc.perform(inWorkspace(theirs, put("/api/flows/" + flowId)).content(WELCOME_DRAFT)).andExpect(status().isNotFound());
        mockMvc.perform(inWorkspace(theirs, get("/api/flows"))).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void refusesABotWithoutAName() throws Exception {
        UUID ours = newWorkspace();
        mockMvc.perform(inWorkspace(ours, post("/api/flows")).content("{\"name\": \"  \"}")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Give your bot a name."));
    }

    @Test
    void refusesAStepHatchDoesNotKnow() throws Exception {
        UUID ours = newWorkspace();
        String flowId = hatch(ours, "Draft");
        String unknownStep = "{\"name\": \"Draft\", \"definition\": {\"nodes\": [{\"id\": \"x\", \"type\": \"teleport\", \"position\": {\"x\": 0, \"y\": 0}}], \"edges\": []}}";
        mockMvc.perform(inWorkspace(ours, put("/api/flows/" + flowId)).content(unknownStep)).andExpect(status().isBadRequest());
    }

    @Test
    void refusesADraftWithoutItsListOfSteps() throws Exception {
        UUID ours = newWorkspace();
        String flowId = hatch(ours, "Draft");
        mockMvc.perform(inWorkspace(ours, put("/api/flows/" + flowId)).content("{\"name\": \"Draft\", \"definition\": {\"edges\": []}}")).andExpect(status().isBadRequest());
    }

    // A null keyword used to pass every check and publish, and then broke the next publish and every incoming message
    @Test
    void refusesAnEmptyKeyword() throws Exception {
        UUID ours = newWorkspace();
        String flowId = hatch(ours, "Draft");
        String emptyKeyword = "{\"name\": \"Draft\", \"definition\": {\"nodes\": [{\"id\": \"trigger\", \"type\": \"trigger\", \"position\": {\"x\": 0, \"y\": 0}, \"keywords\": [null, {\"text\": \"hi\", \"match\": \"EXACT\"}]}], \"edges\": []}}";
        mockMvc.perform(inWorkspace(ours, put("/api/flows/" + flowId)).content(emptyKeyword)).andExpect(status().isBadRequest());
    }

    @Test
    void refusesAKeywordWithoutText() throws Exception {
        UUID ours = newWorkspace();
        String flowId = hatch(ours, "Draft");
        String keywordWithoutText = "{\"name\": \"Draft\", \"definition\": {\"nodes\": [{\"id\": \"trigger\", \"type\": \"trigger\", \"position\": {\"x\": 0, \"y\": 0}, \"keywords\": [{\"text\": null, \"match\": \"EXACT\"}]}], \"edges\": []}}";
        mockMvc.perform(inWorkspace(ours, put("/api/flows/" + flowId)).content(keywordWithoutText)).andExpect(status().isBadRequest());
    }

    private String hatch(UUID workspaceId, String name) throws Exception {
        String body = mockMvc.perform(inWorkspace(workspaceId, post("/api/flows")).content("{\"name\": \"" + name + "\"}")).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private UUID newWorkspace() {
        UUID workspaceId = UUID.randomUUID();
        jdbc.update("INSERT INTO workspaces (id, name, created_at) VALUES (?, ?, now())", workspaceId, "Test workspace");
        return workspaceId;
    }

    private static MockHttpServletRequestBuilder inWorkspace(UUID workspaceId, MockHttpServletRequestBuilder request) {
        return request.with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString()).contentType(MediaType.APPLICATION_JSON);
    }
}

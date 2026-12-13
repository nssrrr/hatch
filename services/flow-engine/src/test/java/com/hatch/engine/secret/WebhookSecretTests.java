package com.hatch.engine.secret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.engine.TestcontainersConfiguration;
import com.hatch.engine.tenancy.WorkspaceTenantResolver;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// The Settings card's webhook secret, through the API the gateway routes to. The same properties as WebhookStepTests,
// localhost setting included, so the two share one Spring context.
@SpringBootTest(properties = { "hatch.engine.webhooks.allow-localhost-for-tests=true", TestcontainersConfiguration.ENCRYPTION_KEY })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WebhookSecretTests {

    private static final String PATH = "/api/connections/webhook-secret";
    private static final String PREFIX = "whsec_";

    private final MockMvc mockMvc;
    private final JsonMapper jsonMapper;
    private final JdbcTemplate jdbc;
    private final UUID workspace = UUID.randomUUID();

    WebhookSecretTests(@Autowired MockMvc mockMvc, @Autowired JsonMapper jsonMapper, @Autowired JdbcTemplate jdbc) {
        this.mockMvc = mockMvc;
        this.jsonMapper = jsonMapper;
        this.jdbc = jdbc;
    }

    @Test
    void makesASecretOnFirstLookAndKeepsIt() throws Exception {
        String first = secretOf(workspace, get(PATH));
        assertThat(first).matches(PREFIX + "[A-Za-z0-9_-]{43}");
        assertThat(secretOf(workspace, get(PATH))).isEqualTo(first);
    }

    @Test
    void saysWhenTheSecretWasMade() throws Exception {
        JsonNode secret = answerTo(workspace, get(PATH));
        assertThat(Instant.parse(secret.get("madeAt").asString())).isBetween(Instant.now().minusSeconds(60), Instant.now());
    }

    @Test
    void givesEachWorkspaceItsOwnSecret() throws Exception {
        assertThat(secretOf(workspace, get(PATH))).isNotEqualTo(secretOf(UUID.randomUUID(), get(PATH)));
    }

    @Test
    void rotatingReplacesTheSecret() throws Exception {
        String old = secretOf(workspace, get(PATH));
        String rotated = secretOf(workspace, post(PATH + "/rotate"));
        assertThat(rotated).isNotEqualTo(old);
        assertThat(secretOf(workspace, get(PATH))).isEqualTo(rotated);
    }

    @Test
    void keepsTheSecretEncrypted() throws Exception {
        String secret = secretOf(workspace, get(PATH));
        String stored = jdbc.queryForObject("SELECT secret_encrypted FROM webhook_secrets WHERE workspace_id = ?", String.class, workspace);
        assertThat(stored).doesNotContain(secret).doesNotContain(secret.substring(PREFIX.length(), 20));
    }

    @Test
    void refusesARequestOutsideAWorkspace() throws Exception {
        mockMvc.perform(get(PATH).with(jwt())).andExpect(status().isBadRequest());
    }

    @Test
    void refusesARequestWithoutASignIn() throws Exception {
        mockMvc.perform(get(PATH).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspace.toString())).andExpect(status().isUnauthorized());
    }

    private String secretOf(UUID workspaceId, MockHttpServletRequestBuilder request) throws Exception {
        return answerTo(workspaceId, request).get("secret").asString();
    }

    private JsonNode answerTo(UUID workspaceId, MockHttpServletRequestBuilder request) throws Exception {
        ResultActions result = mockMvc.perform(request.with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString()));
        String answer = result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return jsonMapper.readTree(answer);
    }
}

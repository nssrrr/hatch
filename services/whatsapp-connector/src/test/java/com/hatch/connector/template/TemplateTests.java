package com.hatch.connector.template;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.connector.TestcontainersConfiguration;
import com.hatch.connector.account.FakeMeta;
import com.hatch.connector.tenancy.WorkspaceTenantResolver;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// Numbers are connected through the API, so the sync uses a token stored the real way. The fake Meta answers 2
// templates a page, so every sync of 3 or more follows the paging.
@SpringBootTest(properties = "hatch.encryption-key=" + TemplateTests.ENCRYPTION_KEY)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TemplateTests {

    static final String ENCRYPTION_KEY = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private static final FakeMeta meta = FakeMeta.start();

    private final MockMvc mockMvc;

    TemplateTests(@Autowired MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @DynamicPropertySource
    static void pointAtFakeMeta(DynamicPropertyRegistry registry) {
        registry.add("hatch.meta.graph-url", meta::url);
    }

    @Test
    void syncAddsEveryTemplateOfTheBusinessAccount() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        meta.setTemplates(wabaId, List.of(approved("101", "order_ready"), approved("102", "hello_world"), approved("103", "class_reminder")));
        ResultActions synced = sync(ours).andExpect(status().isOk());
        synced.andExpect(jsonPath("$.added").value(3)).andExpect(jsonPath("$.updated").value(0)).andExpect(jsonPath("$.removed").value(0));
        list(ours).andExpect(jsonPath("$.length()").value(3)).andExpect(jsonPath("$[0].name").value("class_reminder")).andExpect(jsonPath("$[2].name").value("order_ready"));
    }

    @Test
    void listsATemplateFlattenedForThePage() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        meta.setTemplates(wabaId, List.of(approved("201", "order_ready")));
        sync(ours).andExpect(status().isOk());
        ResultActions result = list(ours).andExpect(jsonPath("$[0].wabaId").value(wabaId)).andExpect(jsonPath("$[0].language").value("en_US")).andExpect(jsonPath("$[0].category").value("UTILITY"));
        result.andExpect(jsonPath("$[0].header.format").value("TEXT")).andExpect(jsonPath("$[0].header.text").value("Hello")).andExpect(jsonPath("$[0].body").value("Hi {{1}}, your order is ready"));
        result.andExpect(jsonPath("$[0].footer").value("Reply STOP to opt out")).andExpect(jsonPath("$[0].buttons[0].type").value("QUICK_REPLY")).andExpect(jsonPath("$[0].buttons[0].text").value("On my way"));
        result.andExpect(jsonPath("$[0].bodyExamples[0]").value("Robin")).andExpect(jsonPath("$[0].header.example").doesNotExist());
    }

    @Test
    void listsEachVariablesExampleAndWhereEachButtonGoes() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        String order = """
                {"name":"order_shipped","components":[{"type":"HEADER","format":"TEXT","text":"Order {{1}}","example":{"header_text":["#1042"]}},{"type":"BODY","text":"Hi {{1}}, order {{2}} is on its way","example":{"body_text":[["Sam","#1042"]]}},{"type":"BUTTONS","buttons":[{"type":"URL","text":"Track it","url":"https://example.com/track"},{"type":"PHONE_NUMBER","text":"Call us","phone_number":"+15550100001"}]}],"language":"en_US","status":"APPROVED","category":"UTILITY","id":"401"}""";
        meta.setTemplates(wabaId, List.of(order));
        sync(ours).andExpect(status().isOk());
        ResultActions result = list(ours).andExpect(jsonPath("$[0].header.example").value("#1042")).andExpect(jsonPath("$[0].bodyExamples[0]").value("Sam")).andExpect(jsonPath("$[0].bodyExamples[1]").value("#1042"));
        result.andExpect(jsonPath("$[0].buttons[0].url").value("https://example.com/track")).andExpect(jsonPath("$[0].buttons[1].phoneNumber").value("+15550100001")).andExpect(jsonPath("$[0].buttons[0].phoneNumber").doesNotExist());
    }

    @Test
    void showsNoRejectionReasonForATemplateMetaDidNotReject() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        meta.setTemplates(wabaId, List.of(approved("301", "order_ready")));
        sync(ours).andExpect(status().isOk());
        list(ours).andExpect(jsonPath("$[0].status").value("APPROVED")).andExpect(jsonPath("$[0].rejectedReason").doesNotExist());
    }

    @Test
    void keepsMetasReasonForARejectedTemplate() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        meta.setTemplates(wabaId, List.of(FakeMeta.template("401", "free_bread", "REJECTED", "PROMOTIONAL", "Free bread for everyone")));
        sync(ours).andExpect(status().isOk());
        list(ours).andExpect(jsonPath("$[0].status").value("REJECTED")).andExpect(jsonPath("$[0].rejectedReason").value("PROMOTIONAL"));
    }

    @Test
    void syncingAgainWithoutChangesChangesNothing() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        meta.setTemplates(wabaId, List.of(approved("501", "order_ready"), approved("502", "hello_world"), approved("503", "class_reminder")));
        sync(ours).andExpect(status().isOk());
        sync(ours).andExpect(jsonPath("$.added").value(0)).andExpect(jsonPath("$.updated").value(0)).andExpect(jsonPath("$.removed").value(0));
    }

    @Test
    void syncUpdatesChangedTemplatesAndRemovesDeletedOnes() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        meta.setTemplates(wabaId, List.of(approved("601", "order_ready"), approved("602", "hello_world")));
        sync(ours).andExpect(status().isOk());
        meta.setTemplates(wabaId, List.of(FakeMeta.template("601", "order_ready", "PAUSED", "NONE", "Hi {{1}}, your order is ready")));
        sync(ours).andExpect(jsonPath("$.added").value(0)).andExpect(jsonPath("$.updated").value(1)).andExpect(jsonPath("$.removed").value(1));
        list(ours).andExpect(jsonPath("$.length()").value(1)).andExpect(jsonPath("$[0].status").value("PAUSED"));
    }

    @Test
    void countsAChangedBodyAsAnUpdate() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        meta.setTemplates(wabaId, List.of(approved("701", "order_ready")));
        sync(ours).andExpect(status().isOk());
        meta.setTemplates(wabaId, List.of(FakeMeta.template("701", "order_ready", "APPROVED", "NONE", "Hi {{1}}, come and get it")));
        sync(ours).andExpect(jsonPath("$.updated").value(1));
        list(ours).andExpect(jsonPath("$[0].body").value("Hi {{1}}, come and get it"));
    }

    @Test
    void neverShowsAnotherWorkspacesTemplates() throws Exception {
        UUID theirs = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(theirs);
        meta.setTemplates(wabaId, List.of(approved("801", "order_ready")));
        sync(theirs).andExpect(status().isOk());
        list(UUID.randomUUID()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void syncWithoutAConnectedNumberChangesNothing() throws Exception {
        sync(UUID.randomUUID()).andExpect(status().isOk()).andExpect(jsonPath("$.added").value(0)).andExpect(jsonPath("$.removed").value(0));
    }

    @Test
    void saysWhichAccountMetaRefusedAndWhy() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        meta.expireTokenOf(wabaId);
        ResultActions result = sync(ours).andExpect(status().isOk()).andExpect(jsonPath("$.refused.length()").value(1));
        result.andExpect(jsonPath("$.refused[0].wabaId").value(wabaId)).andExpect(jsonPath("$.refused[0].reason").value(containsString("Session has expired")));
    }

    @Test
    void keepsSyncingTheOtherAccountsWhenMetaRefusesOne() throws Exception {
        UUID ours = UUID.randomUUID();
        String refusedWabaId = connectedBusinessAccount(ours);
        String otherWabaId = connectedBusinessAccount(ours);
        meta.expireTokenOf(refusedWabaId);
        meta.setTemplates(otherWabaId, List.of(approved("601", "order_ready"), approved("602", "hello_world"), approved("603", "class_reminder")));
        ResultActions result = sync(ours).andExpect(status().isOk()).andExpect(jsonPath("$.added").value(3));
        result.andExpect(jsonPath("$.refused.length()").value(1)).andExpect(jsonPath("$.refused[0].wabaId").value(refusedWabaId));
        list(ours).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void refusesNothingWhenMetaSharesEveryAccount() throws Exception {
        UUID ours = UUID.randomUUID();
        connectedBusinessAccount(ours);
        sync(ours).andExpect(status().isOk()).andExpect(jsonPath("$.refused.length()").value(0));
    }

    @Test
    void connectingANumberBringsInItsTemplates() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = meta.addBusinessAccount();
        meta.setTemplates(wabaId, List.of(approved("901", "order_ready"), approved("902", "hello_world"), approved("903", "class_reminder")));
        connect(ours, wabaId);
        list(ours).andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void connectsTheNumberEvenWhenMetaRefusesItsTemplates() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = meta.addBusinessAccount();
        meta.expireTokenOf(wabaId);
        connect(ours, wabaId);
        list(ours).andExpect(jsonPath("$.length()").value(0));
    }

    private static String approved(String id, String name) {
        return FakeMeta.template(id, name, "APPROVED", "NONE", "Hi {{1}}, your order is ready");
    }

    private String connectedBusinessAccount(UUID workspaceId) throws Exception {
        String wabaId = meta.addBusinessAccount();
        connect(workspaceId, wabaId);
        return wabaId;
    }

    private void connect(UUID workspaceId, String wabaId) throws Exception {
        String body = """
                {"phoneNumberId":"%s","wabaId":"%s","accessToken":"%s"}""".formatted(meta.addNumber(wabaId), wabaId, FakeMeta.VALID_TOKEN);
        mockMvc.perform(asWorkspace(post("/api/whatsapp/accounts"), workspaceId).contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
    }

    private ResultActions sync(UUID workspaceId) throws Exception {
        return mockMvc.perform(asWorkspace(post("/api/templates/sync"), workspaceId));
    }

    private ResultActions list(UUID workspaceId) throws Exception {
        return mockMvc.perform(asWorkspace(get("/api/templates"), workspaceId)).andExpect(status().isOk());
    }

    private static MockHttpServletRequestBuilder asWorkspace(MockHttpServletRequestBuilder request, UUID workspaceId) {
        return request.with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString());
    }
}

package com.hatch.connector.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.connector.TestcontainersConfiguration;
import com.hatch.connector.messaging.MessagingConfig;
import com.hatch.connector.tenancy.WorkspaceTenantResolver;
import com.hatch.events.AccountConnected;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(properties = "hatch.encryption-key=" + TokenCipherTests.KEY)
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class WhatsAppAccountTests {

    private static final FakeMeta meta = FakeMeta.start();

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;
    private final TokenCipher cipher;
    private final AmqpAdmin rabbitAdmin;
    private final RabbitTemplate rabbit;
    private final JsonMapper jsonMapper;

    WhatsAppAccountTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc, @Autowired TokenCipher cipher, @Autowired AmqpAdmin rabbitAdmin, @Autowired RabbitTemplate rabbit, @Autowired JsonMapper jsonMapper) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.rabbitAdmin = rabbitAdmin;
        this.rabbit = rabbit;
        this.jsonMapper = jsonMapper;
    }

    @DynamicPropertySource
    static void pointAtFakeMeta(DynamicPropertyRegistry registry) {
        registry.add("hatch.meta.graph-url", meta::url);
    }

    @Test
    void connectsANumberMetaConfirms() throws Exception {
        String wabaId = meta.addBusinessAccount();
        String phoneNumberId = meta.addNumber(wabaId);
        ResultActions result = connect(UUID.randomUUID(), wabaId, phoneNumberId, FakeMeta.VALID_TOKEN);
        result.andExpect(status().isOk()).andExpect(jsonPath("$.displayNumber").value(FakeMeta.DISPLAY_NUMBER)).andExpect(jsonPath("$.verifiedName").value(FakeMeta.VERIFIED_NAME));
    }

    @Test
    void neverReturnsTheAccessToken() throws Exception {
        String wabaId = meta.addBusinessAccount();
        ResultActions result = connect(UUID.randomUUID(), wabaId, meta.addNumber(wabaId), FakeMeta.VALID_TOKEN);
        result.andExpect(status().isOk()).andExpect(content().string(not(containsString(FakeMeta.VALID_TOKEN))));
    }

    @Test
    void subscribesHatchToTheBusinessAccount() throws Exception {
        String wabaId = meta.addBusinessAccount();
        connect(UUID.randomUUID(), wabaId, meta.addNumber(wabaId), FakeMeta.VALID_TOKEN).andExpect(status().isOk());
        assertThat(meta.subscribedWabas()).contains(wabaId);
    }

    @Test
    void storesTheAccessTokenOnlyEncrypted() throws Exception {
        String wabaId = meta.addBusinessAccount();
        String phoneNumberId = meta.addNumber(wabaId);
        connect(UUID.randomUUID(), wabaId, phoneNumberId, FakeMeta.VALID_TOKEN).andExpect(status().isOk());
        String stored = jdbc.queryForObject("SELECT access_token_encrypted FROM whatsapp_accounts WHERE phone_number_id = ?", String.class, phoneNumberId);
        assertThat(stored).doesNotContain(FakeMeta.VALID_TOKEN);
        assertThat(cipher.decrypt(stored)).isEqualTo(FakeMeta.VALID_TOKEN);
    }

    @Test
    void explainsWhenMetaRejectsTheToken() throws Exception {
        String wabaId = meta.addBusinessAccount();
        ResultActions result = connect(UUID.randomUUID(), wabaId, meta.addNumber(wabaId), "an-expired-token");
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(containsString("Invalid OAuth access token")));
    }

    @Test
    void refusesANumberFromAnotherBusinessAccount() throws Exception {
        String wabaId = meta.addBusinessAccount();
        String otherWabaId = meta.addBusinessAccount();
        ResultActions result = connect(UUID.randomUUID(), wabaId, meta.addNumber(otherWabaId), FakeMeta.VALID_TOKEN);
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(containsString("isn't in WhatsApp Business Account " + wabaId)));
        assertThat(meta.subscribedWabas()).doesNotContain(wabaId);
    }

    @Test
    void refusesIdsThatAreNotNumbers() throws Exception {
        connect(UUID.randomUUID(), meta.addBusinessAccount(), "my phone", FakeMeta.VALID_TOKEN).andExpect(status().isBadRequest());
    }

    @Test
    void refusesToConnectOutsideAWorkspace() throws Exception {
        String wabaId = meta.addBusinessAccount();
        String body = requestBody(wabaId, meta.addNumber(wabaId), FakeMeta.VALID_TOKEN);
        MockHttpServletRequestBuilder request = post("/api/whatsapp/accounts").with(jwt()).contentType(MediaType.APPLICATION_JSON);
        mockMvc.perform(request.content(body)).andExpect(status().isBadRequest());
    }

    @Test
    void saysSoWhenMetaIsUnreachable() throws Exception {
        ResultActions result = connect(UUID.randomUUID(), FakeMeta.BROKEN_WABA, FakeMeta.randomId(), FakeMeta.VALID_TOKEN);
        result.andExpect(status().isBadGateway()).andExpect(jsonPath("$.detail").value(containsString("Couldn't reach Meta")));
    }

    @Test
    void showsANumberOnlyToItsOwnWorkspace() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = meta.addBusinessAccount();
        String phoneNumberId = meta.addNumber(wabaId);
        connect(ours, wabaId, phoneNumberId, FakeMeta.VALID_TOKEN).andExpect(status().isOk());
        list(ours).andExpect(jsonPath("$[0].phoneNumberId").value(phoneNumberId));
        list(UUID.randomUUID()).andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void refusesANumberAlreadyConnectedToAnotherWorkspace() throws Exception {
        String wabaId = meta.addBusinessAccount();
        String phoneNumberId = meta.addNumber(wabaId);
        connect(UUID.randomUUID(), wabaId, phoneNumberId, FakeMeta.VALID_TOKEN).andExpect(status().isOk());
        connect(UUID.randomUUID(), wabaId, phoneNumberId, FakeMeta.VALID_TOKEN).andExpect(status().isConflict());
    }

    @Test
    void connectingAgainKeepsOneAccountForTheNumber() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = meta.addBusinessAccount();
        String phoneNumberId = meta.addNumber(wabaId);
        connect(ours, wabaId, phoneNumberId, FakeMeta.VALID_TOKEN).andExpect(status().isOk());
        connect(ours, wabaId, phoneNumberId, FakeMeta.VALID_TOKEN).andExpect(status().isOk());
        list(ours).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void announcesTheConnectedNumber() throws Exception {
        Queue queue = rabbitAdmin.declareQueue();
        Binding binding = BindingBuilder.bind(queue).to(new TopicExchange(MessagingConfig.EVENTS_EXCHANGE)).with(AccountConnected.ROUTING_KEY);
        rabbitAdmin.declareBinding(binding);
        UUID ours = UUID.randomUUID();
        String wabaId = meta.addBusinessAccount();
        String phoneNumberId = meta.addNumber(wabaId);
        connect(ours, wabaId, phoneNumberId, FakeMeta.VALID_TOKEN).andExpect(status().isOk());
        Message message = rabbit.receive(queue.getName(), 5000);
        AccountConnected event = jsonMapper.readValue(message.getBody(), AccountConnected.class);
        assertThat(event.workspaceId()).isEqualTo(ours);
        assertThat(event.phoneNumberId()).isEqualTo(phoneNumberId);
        assertThat(event.displayNumber()).isEqualTo(FakeMeta.DISPLAY_NUMBER);
    }

    private ResultActions connect(UUID workspaceId, String wabaId, String phoneNumberId, String accessToken) throws Exception {
        MockHttpServletRequestBuilder request = post("/api/whatsapp/accounts").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString());
        request.contentType(MediaType.APPLICATION_JSON).content(requestBody(wabaId, phoneNumberId, accessToken));
        return mockMvc.perform(request);
    }

    private ResultActions list(UUID workspaceId) throws Exception {
        MockHttpServletRequestBuilder request = get("/api/whatsapp/accounts").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString());
        return mockMvc.perform(request).andExpect(status().isOk());
    }

    private static String requestBody(String wabaId, String phoneNumberId, String accessToken) {
        return """
                {"phoneNumberId":"%s","wabaId":"%s","accessToken":"%s"}""".formatted(phoneNumberId, wabaId, accessToken);
    }
}

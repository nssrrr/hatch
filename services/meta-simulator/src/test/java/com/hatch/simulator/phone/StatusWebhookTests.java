package com.hatch.simulator.phone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.simulator.FakeHatch;
import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// The business replies through the Graph API, and the simulator reports the reply's progress to Hatch (a fake one here)
// with status webhooks, the way Meta does. Every test writes as its own customer, so the chats don't mix.
@SpringBootTest(properties = { "simulator.app-secret=test-app-secret", "simulator.password=" + StatusWebhookTests.PASSWORD })
@AutoConfigureMockMvc
class StatusWebhookTests {

    static final String PASSWORD = "test-password";

    private static final String BAKERY_WABA = "102030405060701";
    private static final String BAKERY_NUMBER = "109876543210001";
    private static final String BAKERY_TOKEN = "Bearer EAASIMsunnysidebakery0001";
    private static final Duration PATIENCE = Duration.ofSeconds(5);
    private static final FakeHatch hatch = FakeHatch.start();

    private final MockMvc mockMvc;

    StatusWebhookTests(@Autowired MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @DynamicPropertySource
    static void webhooksGoToTheFakeHatch(DynamicPropertyRegistry registry) {
        registry.add("simulator.webhook-url", hatch::webhookUrl);
    }

    @BeforeAll
    static void subscribeTheBakery(@Autowired MockMvc mockMvc) throws Exception {
        mockMvc.perform(post("/v27.0/" + BAKERY_WABA + "/subscribed_apps").header("Authorization", BAKERY_TOKEN)).andExpect(status().isOk());
    }

    @Test
    void reportsAReplySentThenDelivered() throws Exception {
        String customer = newCustomer();
        customerWrites(customer);
        String wamid = businessReplies(customer);
        List<DocumentContext> statuses = await().atMost(PATIENCE).until(() -> statusesOf(wamid), (found) -> found.size() == 2);
        assertThat(statusOf(statuses.get(0))).isEqualTo("sent");
        assertThat(statusOf(statuses.get(1))).isEqualTo("delivered");
    }

    @Test
    void shapesAStatusWebhookLikeMeta() throws Exception {
        String customer = newCustomer();
        customerWrites(customer);
        String wamid = businessReplies(customer);
        DocumentContext webhook = await().atMost(PATIENCE).until(() -> statusesOf(wamid), (found) -> !found.isEmpty()).getFirst();
        assertThat(webhook.read("$.object", String.class)).isEqualTo("whatsapp_business_account");
        assertThat(webhook.read("$.entry[0].id", String.class)).isEqualTo(BAKERY_WABA);
        assertThat(webhook.read("$.entry[0].changes[0].field", String.class)).isEqualTo("messages");
        assertThat(webhook.read("$.entry[0].changes[0].value.metadata.phone_number_id", String.class)).isEqualTo(BAKERY_NUMBER);
        assertThat(webhook.read("$.entry[0].changes[0].value.statuses[0].recipient_id", String.class)).isEqualTo(customer);
        assertThat(webhook.read("$.entry[0].changes[0].value.statuses[0].timestamp", String.class)).containsOnlyDigits();
        assertThat(webhook.read("$.entry[0].changes[0].value", Map.class)).doesNotContainKeys("messages", "contacts");
    }

    @Test
    void marksADeliveredReplyReadWhenTheCustomerOpensTheChat() throws Exception {
        String customer = newCustomer();
        customerWrites(customer);
        String wamid = businessReplies(customer);
        await().atMost(PATIENCE).until(() -> statusesOf(wamid), (found) -> found.size() == 2);
        openChat(customer);
        List<DocumentContext> statuses = await().atMost(PATIENCE).until(() -> statusesOf(wamid), (found) -> found.size() == 3);
        assertThat(statusOf(statuses.get(2))).isEqualTo("read");
    }

    @Test
    void readsNothingBeforeItReachedThePhone() throws Exception {
        String customer = newCustomer();
        customerWrites(customer);
        String wamid = businessReplies(customer);
        openChat(customer);
        List<DocumentContext> statuses = await().atMost(PATIENCE).until(() -> statusesOf(wamid), (found) -> found.size() == 2);
        assertThat(statusOf(statuses.get(1))).isEqualTo("delivered");
    }

    @Test
    void failsAReplyToACustomerWhoHasNotWrittenIn24Hours() throws Exception {
        String wamid = businessReplies(newCustomer());
        DocumentContext webhook = await().atMost(PATIENCE).until(() -> statusesOf(wamid), (found) -> !found.isEmpty()).getFirst();
        assertThat(statusOf(webhook)).isEqualTo("failed");
        assertThat(webhook.read("$.entry[0].changes[0].value.statuses[0].errors[0].code", Integer.class)).isEqualTo(131047);
        assertThat(webhook.read("$.entry[0].changes[0].value.statuses[0].errors[0].error_data.details", String.class)).startsWith("Message failed to send because more than 24 hours have passed");
    }

    private void customerWrites(String customer) throws Exception {
        String message = "{\"phone_number_id\":\"" + BAKERY_NUMBER + "\",\"customer_name\":\"Robin Fields\",\"customer_wa_id\":\"" + customer + "\",\"text\":\"Any croissants left?\"}";
        mockMvc.perform(post("/sim/api/messages").with(httpBasic("hatch", PASSWORD)).contentType(MediaType.APPLICATION_JSON).content(message)).andExpect(status().isOk());
    }

    private String businessReplies(String customer) throws Exception {
        String body = "{\"messaging_product\":\"whatsapp\",\"recipient_type\":\"individual\",\"to\":\"" + customer + "\",\"type\":\"text\",\"text\":{\"body\":\"Yes, until noon\"}}";
        MockHttpServletRequestBuilder request = post("/v27.0/" + BAKERY_NUMBER + "/messages").header("Authorization", BAKERY_TOKEN).contentType(MediaType.APPLICATION_JSON);
        MvcResult accepted = mockMvc.perform(request.content(body)).andExpect(status().isOk()).andReturn();
        return JsonPath.read(accepted.getResponse().getContentAsString(), "$.messages[0].id");
    }

    private void openChat(String customer) throws Exception {
        String chat = "{\"phone_number_id\":\"" + BAKERY_NUMBER + "\",\"customer_wa_id\":\"" + customer + "\"}";
        mockMvc.perform(post("/sim/api/chats/read").with(httpBasic("hatch", PASSWORD)).contentType(MediaType.APPLICATION_JSON).content(chat)).andExpect(status().isNoContent());
    }

    // The status webhooks Hatch got for one message, in the order they arrived
    private static List<DocumentContext> statusesOf(String wamid) {
        List<DocumentContext> statuses = new ArrayList<>();
        for (FakeHatch.Received received : hatch.received()) {
            if (!received.text().contains("\"statuses\"") || !received.text().contains(wamid)) continue;
            statuses.add(JsonPath.parse(received.text()));
        }
        return statuses;
    }

    private static String statusOf(DocumentContext webhook) {
        return webhook.read("$.entry[0].changes[0].value.statuses[0].status", String.class);
    }

    private static String newCustomer() {
        return String.valueOf(ThreadLocalRandom.current().nextLong(15_550_000_000L, 15_559_999_999L));
    }
}

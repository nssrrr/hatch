package com.hatch.simulator.phone;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.simulator.FakeHatch;
import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// A pretend customer writes on the phone, and the simulator passes it to Hatch (a fake one here) the way Meta would
@SpringBootTest(properties = { "simulator.app-secret=" + CustomerMessageTests.APP_SECRET, "simulator.password=" + CustomerMessageTests.PASSWORD })
@AutoConfigureMockMvc
class CustomerMessageTests {

    static final String APP_SECRET = "test-app-secret";
    static final String PASSWORD = "test-password";

    private static final String BAKERY_WABA = "102030405060701";
    private static final String BAKERY_NUMBER = "109876543210001";
    private static final String GYM_NUMBER = "109876543210002";
    private static final FakeHatch hatch = FakeHatch.start();

    private final MockMvc mockMvc;

    CustomerMessageTests(@Autowired MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @DynamicPropertySource
    static void webhooksGoToTheFakeHatch(DynamicPropertyRegistry registry) {
        registry.add("simulator.webhook-url", hatch::webhookUrl);
    }

    @BeforeEach
    void resetTheFakeHatch() {
        hatch.reset();
    }

    @Test
    void sendsACustomerMessageToHatchShapedLikeMeta() throws Exception {
        subscribeTheBakery();
        send(BAKERY_NUMBER, "Do you have sourdough today?").andExpect(status().isOk()).andExpect(jsonPath("$.http_status").value(200));
        assertThat(hatch.received()).hasSize(1);
        assertThat(hatch.received().getFirst().contentType()).startsWith("application/json");
        DocumentContext webhook = JsonPath.parse(hatch.received().getFirst().text());
        assertThat(webhook.read("$.object", String.class)).isEqualTo("whatsapp_business_account");
        assertThat(webhook.read("$.entry[0].id", String.class)).isEqualTo(BAKERY_WABA);
        assertThat(webhook.read("$.entry[0].changes[0].field", String.class)).isEqualTo("messages");
        assertThat(webhook.read("$.entry[0].changes[0].value.messaging_product", String.class)).isEqualTo("whatsapp");
        assertThat(webhook.read("$.entry[0].changes[0].value.metadata.display_phone_number", String.class)).isEqualTo("15550100001");
        assertThat(webhook.read("$.entry[0].changes[0].value.metadata.phone_number_id", String.class)).isEqualTo(BAKERY_NUMBER);
        assertThat(webhook.read("$.entry[0].changes[0].value.contacts[0].profile.name", String.class)).isEqualTo("Robin Fields");
        assertThat(webhook.read("$.entry[0].changes[0].value.contacts[0].wa_id", String.class)).isEqualTo("15550199001");
        assertThat(webhook.read("$.entry[0].changes[0].value.messages[0].from", String.class)).isEqualTo("15550199001");
        assertThat(webhook.read("$.entry[0].changes[0].value.messages[0].id", String.class)).startsWith("wamid.");
        assertThat(webhook.read("$.entry[0].changes[0].value.messages[0].timestamp", String.class)).containsOnlyDigits();
        assertThat(webhook.read("$.entry[0].changes[0].value.messages[0].type", String.class)).isEqualTo("text");
        assertThat(webhook.read("$.entry[0].changes[0].value.messages[0].text.body", String.class)).isEqualTo("Do you have sourdough today?");
    }

    @Test
    void signsTheExactBytesItSends() throws Exception {
        subscribeTheBakery();
        send(BAKERY_NUMBER, "Is the café open on Sunday?").andExpect(status().isOk());
        FakeHatch.Received webhook = hatch.received().getFirst();
        assertThat(webhook.signature()).isEqualTo("sha256=" + hmacOf(webhook.body()));
    }

    @Test
    void givesEveryMessageItsOwnWamid() throws Exception {
        subscribeTheBakery();
        send(BAKERY_NUMBER, "One").andExpect(status().isOk());
        send(BAKERY_NUMBER, "Two").andExpect(status().isOk());
        String first = JsonPath.read(hatch.received().get(0).text(), "$.entry[0].changes[0].value.messages[0].id");
        String second = JsonPath.read(hatch.received().get(1).text(), "$.entry[0].changes[0].value.messages[0].id");
        assertThat(first).isNotEqualTo(second);
    }

    // No test in this class subscribes the gym. Keep it that way, or this test can't tell anything apart.
    @Test
    void sendsNothingWhenTheBusinessHasNotSubscribed() throws Exception {
        ResultActions result = send(GYM_NUMBER, "Are you open late?");
        result.andExpect(status().isOk()).andExpect(jsonPath("$.http_status").doesNotExist()).andExpect(jsonPath("$.result").value(containsString("hasn't subscribed an app")));
        assertThat(hatch.received()).isEmpty();
        ResultActions state = mockMvc.perform(get("/sim/api/state").with(httpBasic("hatch", PASSWORD)));
        state.andExpect(jsonPath("$.messages[?(@.phone_number_id == '" + GYM_NUMBER + "')].text").value(contains("Are you open late?")));
    }

    @Test
    void logsWhatHatchAnswered() throws Exception {
        subscribeTheBakery();
        hatch.answerWith(401);
        send(BAKERY_NUMBER, "Hello?").andExpect(status().isOk()).andExpect(jsonPath("$.http_status").value(401));
        ResultActions state = mockMvc.perform(get("/sim/api/state").with(httpBasic("hatch", PASSWORD)));
        state.andExpect(jsonPath("$.deliveries[0].http_status").value(401)).andExpect(jsonPath("$.deliveries[0].result").value(startsWith("Hatch answered 401")));
    }

    @Test
    void refusesAMessageWithoutText() throws Exception {
        send(BAKERY_NUMBER, "   ").andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("Type a message first"));
    }

    // The page's API only takes JSON, which is what keeps other sites from posting to it
    @Test
    void refusesAFormPost() throws Exception {
        ResultActions result = mockMvc.perform(post("/sim/api/messages").with(httpBasic("hatch", PASSWORD)).contentType(MediaType.APPLICATION_FORM_URLENCODED).content("text=hi"));
        result.andExpect(status().isUnsupportedMediaType());
    }

    private void subscribeTheBakery() throws Exception {
        mockMvc.perform(post("/v27.0/" + BAKERY_WABA + "/subscribed_apps").header("Authorization", "Bearer EAASIMsunnysidebakery0001")).andExpect(status().isOk());
    }

    private ResultActions send(String phoneNumberId, String text) throws Exception {
        String message = "{\"phone_number_id\":\"" + phoneNumberId + "\",\"customer_name\":\"Robin Fields\",\"customer_wa_id\":\"+1 555 019 9001\",\"text\":\"" + text + "\"}";
        return mockMvc.perform(post("/sim/api/messages").with(httpBasic("hatch", PASSWORD)).contentType(MediaType.APPLICATION_JSON).content(message));
    }

    private static String hmacOf(byte[] body) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(body));
    }
}

package com.hatch.simulator.template;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.simulator.FakeHatch;
import com.jayway.jsonpath.DocumentContext;
import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Reviewing and submitting templates from the simulator's page, and the webhooks Hatch (a fake one here) gets, as Meta
// would send them. Templates stay changed for the whole class, so every test works on a template of its own.
@SpringBootTest(properties = { "simulator.app-secret=test-app-secret", "simulator.password=" + TemplateReviewTests.PASSWORD })
@AutoConfigureMockMvc
class TemplateReviewTests {

    static final String PASSWORD = "test-password";

    private static final String BAKERY_WABA = "102030405060701";
    private static final String BAKERY_TOKEN = "Bearer EAASIMsunnysidebakery0001";
    private static final String HELLO_WORLD = "1240000000000101";
    private static final String WEEKEND_OFFER = "1240000000000104";
    private static final String FREE_BREAD = "1240000000000105";
    private static final String GYM_CLASS_REMINDER = "1240000000000202";
    private static final FakeHatch hatch = FakeHatch.start();

    private final MockMvc mockMvc;

    TemplateReviewTests(@Autowired MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @DynamicPropertySource
    static void webhooksGoToTheFakeHatch(DynamicPropertyRegistry registry) {
        registry.add("simulator.webhook-url", hatch::webhookUrl);
    }

    // Only the bakery: Nest Fitness stays unsubscribed, as if its number was never connected in Hatch
    @BeforeAll
    static void subscribeTheBakery(@Autowired MockMvc mockMvc) throws Exception {
        mockMvc.perform(post("/v27.0/" + BAKERY_WABA + "/subscribed_apps").header("Authorization", BAKERY_TOKEN)).andExpect(status().isOk());
    }

    @Test
    void tellsHatchAboutARejectionLikeMeta() throws Exception {
        review(WEEKEND_OFFER, "{\"status\":\"REJECTED\",\"rejected_reason\":\"INCORRECT_CATEGORY\"}").andExpect(status().isOk()).andExpect(jsonPath("$.http_status").value(200));
        DocumentContext webhook = webhookAbout(WEEKEND_OFFER);
        assertThat(webhook.read("$.object", String.class)).isEqualTo("whatsapp_business_account");
        assertThat(webhook.read("$.entry[0].id", String.class)).isEqualTo(BAKERY_WABA);
        assertThat(webhook.read("$.entry[0].time", Long.class)).isPositive();
        assertThat(webhook.read("$.entry[0].changes[0].field", String.class)).isEqualTo("message_template_status_update");
        assertThat(webhook.read("$.entry[0].changes[0].value.event", String.class)).isEqualTo("REJECTED");
        assertThat(webhook.read("$.entry[0].changes[0].value.message_template_id", Long.class)).isEqualTo(Long.parseLong(WEEKEND_OFFER));
        assertThat(webhook.read("$.entry[0].changes[0].value.message_template_name", String.class)).isEqualTo("weekend_offer");
        assertThat(webhook.read("$.entry[0].changes[0].value.message_template_language", String.class)).isEqualTo("en_US");
        assertThat(webhook.read("$.entry[0].changes[0].value.reason", String.class)).isEqualTo("INCORRECT_CATEGORY");
    }

    @Test
    void listsAReviewedTemplateWithItsNewStatus() throws Exception {
        review(FREE_BREAD, "{\"status\":\"APPROVED\"}").andExpect(status().isOk());
        ResultActions listed = mockMvc.perform(get("/v27.0/" + BAKERY_WABA + "/message_templates").header("Authorization", BAKERY_TOKEN));
        listed.andExpect(jsonPath("$.data[?(@.id == '" + FREE_BREAD + "')].status").value("APPROVED")).andExpect(jsonPath("$.data[?(@.id == '" + FREE_BREAD + "')].rejected_reason").value("NONE"));
    }

    @Test
    void sendsNoneAsTheReasonForAnythingButARejection() throws Exception {
        review(HELLO_WORLD, "{\"status\":\"PAUSED\",\"rejected_reason\":\"SCAM\"}").andExpect(status().isOk());
        DocumentContext webhook = webhookAbout(HELLO_WORLD);
        assertThat(webhook.read("$.entry[0].changes[0].value.event", String.class)).isEqualTo("PAUSED");
        assertThat(webhook.read("$.entry[0].changes[0].value.reason", String.class)).isEqualTo("NONE");
    }

    @Test
    void refusesARejectionWithoutAReason() throws Exception {
        review(WEEKEND_OFFER, "{\"status\":\"REJECTED\"}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("A rejection needs a reason, like PROMOTIONAL or INVALID_FORMAT"));
    }

    @Test
    void logsAReviewOfABusinessThatHasNotSubscribedAsNotSent() throws Exception {
        ResultActions result = review(GYM_CLASS_REMINDER, "{\"status\":\"PAUSED\"}").andExpect(status().isOk());
        result.andExpect(jsonPath("$.http_status").doesNotExist()).andExpect(jsonPath("$.result").value(startsWith("Not sent")));
        assertThat(webhooksAbout(GYM_CLASS_REMINDER)).isEmpty();
    }

    @Test
    void listsASubmittedTemplateAsWaitingForReview() throws Exception {
        String submission = "{\"waba_id\":\"" + BAKERY_WABA + "\",\"name\":\"spring_menu\",\"language\":\"en_GB\",\"category\":\"MARKETING\",\"body\":\"Our spring menu is here!\"}";
        ResultActions submitted = mockMvc.perform(post("/sim/api/templates").with(httpBasic("hatch", PASSWORD)).contentType(MediaType.APPLICATION_JSON).content(submission));
        submitted.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PENDING"));
        String id = JsonPath.read(submitted.andReturn().getResponse().getContentAsString(), "$.id");
        ResultActions listed = mockMvc.perform(get("/v27.0/" + BAKERY_WABA + "/message_templates").header("Authorization", BAKERY_TOKEN));
        listed.andExpect(jsonPath("$.data[?(@.id == '" + id + "')].name").value("spring_menu")).andExpect(jsonPath("$.data[?(@.id == '" + id + "')].components[0].text").value("Our spring menu is here!"));
    }

    @Test
    void refusesATemplateNameMetaWouldRefuse() throws Exception {
        String submission = "{\"waba_id\":\"" + BAKERY_WABA + "\",\"name\":\"Spring Menu\",\"language\":\"en_GB\",\"category\":\"MARKETING\",\"body\":\"Our spring menu is here!\"}";
        mockMvc.perform(post("/sim/api/templates").with(httpBasic("hatch", PASSWORD)).contentType(MediaType.APPLICATION_JSON).content(submission)).andExpect(status().isBadRequest());
    }

    private ResultActions review(String templateId, String review) throws Exception {
        return mockMvc.perform(post("/sim/api/templates/" + templateId + "/review").with(httpBasic("hatch", PASSWORD)).contentType(MediaType.APPLICATION_JSON).content(review));
    }

    // Reviews are sent before the page gets its answer, so the webhook is already there
    private DocumentContext webhookAbout(String templateId) {
        List<DocumentContext> webhooks = webhooksAbout(templateId);
        assertThat(webhooks).hasSize(1);
        return webhooks.getFirst();
    }

    private List<DocumentContext> webhooksAbout(String templateId) {
        List<DocumentContext> found = new ArrayList<>();
        for (FakeHatch.Received received : hatch.received()) {
            DocumentContext webhook = JsonPath.parse(received.text());
            List<Long> ids = webhook.read("$.entry[*].changes[*].value.message_template_id");
            if (!ids.contains(Long.parseLong(templateId))) continue;
            found.add(webhook);
        }
        return found;
    }
}

package com.hatch.simulator.graph;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.simulator.business.Businesses;
import com.jayway.jsonpath.JsonPath;
import com.hatch.simulator.phone.ChatMessage;
import com.hatch.simulator.phone.Phone;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// The calls Hatch's connector makes when a number is connected, with the seeded "Sunny Side Bakery" and "Nest Fitness"
@SpringBootTest(properties = { "simulator.app-secret=test-app-secret", "simulator.password=test-password" })
@AutoConfigureMockMvc
class GraphApiTests {

    private static final String BAKERY_WABA = "102030405060701";
    private static final String BAKERY_NUMBER = "109876543210001";
    private static final String BAKERY_TOKEN = "Bearer EAASIMsunnysidebakery0001";
    private static final String GYM_TOKEN = "Bearer EAASIMnestfitness0002";

    private final MockMvc mockMvc;
    private final Businesses businesses;
    private final Phone phone;

    GraphApiTests(@Autowired MockMvc mockMvc, @Autowired Businesses businesses, @Autowired Phone phone) {
        this.mockMvc = mockMvc;
        this.businesses = businesses;
        this.phone = phone;
    }

    @Test
    void listsTheBusinessNumberForItsOwnToken() throws Exception {
        ResultActions result = mockMvc.perform(get("/v27.0/" + BAKERY_WABA + "/phone_numbers").param("fields", "id,display_phone_number,verified_name").header("Authorization", BAKERY_TOKEN));
        result.andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(BAKERY_NUMBER)).andExpect(jsonPath("$.data[0].display_phone_number").value("+1 555-010-0001"));
        result.andExpect(jsonPath("$.data[0].verified_name").value("Sunny Side Bakery"));
    }

    @Test
    void acceptsAnyGraphApiVersion() throws Exception {
        mockMvc.perform(get("/v19.0/" + BAKERY_WABA + "/phone_numbers").header("Authorization", BAKERY_TOKEN)).andExpect(status().isOk());
    }

    @Test
    void refusesAnUnknownTokenLikeMeta() throws Exception {
        ResultActions result = mockMvc.perform(get("/v27.0/" + BAKERY_WABA + "/phone_numbers").header("Authorization", "Bearer a-guess"));
        result.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.error.code").value(190)).andExpect(jsonPath("$.error.type").value("OAuthException"));
        result.andExpect(jsonPath("$.error.message").value("Invalid OAuth access token - Cannot parse access token"));
    }

    @Test
    void refusesACallWithoutAToken() throws Exception {
        ResultActions result = mockMvc.perform(get("/v27.0/" + BAKERY_WABA + "/phone_numbers"));
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value(104));
    }

    @Test
    void refusesABusinessAccountTheTokenCannotSee() throws Exception {
        ResultActions result = mockMvc.perform(get("/v27.0/" + BAKERY_WABA + "/phone_numbers").header("Authorization", GYM_TOKEN));
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value(100)).andExpect(jsonPath("$.error.error_subcode").value(33));
    }

    @Test
    void refusesAnUnknownBusinessAccount() throws Exception {
        ResultActions result = mockMvc.perform(post("/v27.0/999999999999999/subscribed_apps").header("Authorization", BAKERY_TOKEN));
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value(startsWith("Unsupported post request. Object with ID '999999999999999'")));
    }

    @Test
    @DirtiesContext
    void deliversATextMessageToTheCustomersPhone() throws Exception {
        ResultActions result = sendMessage(BAKERY_NUMBER, BAKERY_TOKEN, textTo("+1 555 019 9001", "Yes, in green too!"));
        result.andExpect(status().isOk()).andExpect(jsonPath("$.messaging_product").value("whatsapp")).andExpect(jsonPath("$.contacts[0].wa_id").value("15550199001"));
        result.andExpect(jsonPath("$.messages[0].id").value(startsWith("wamid.")));
        ChatMessage delivered = phone.messages().getLast();
        assertThat(delivered.sender()).isEqualTo(ChatMessage.Sender.BUSINESS);
        assertThat(delivered.customerWaId()).isEqualTo("15550199001");
        assertThat(delivered.text()).isEqualTo("Yes, in green too!");
    }

    @Test
    @DirtiesContext
    void deliversAnApprovedTemplateFilledInToACustomerWhoNeverWrote() throws Exception {
        String orderReady = templateTo("15550199009", "order_ready", "en_US", "{\"type\":\"body\",\"parameters\":[{\"type\":\"text\",\"text\":\"Sam\"},{\"type\":\"text\",\"text\":\"#2001\"}]}");
        sendMessage(BAKERY_NUMBER, BAKERY_TOKEN, orderReady).andExpect(status().isOk()).andExpect(jsonPath("$.messages[0].id").value(startsWith("wamid.")));
        ChatMessage delivered = phone.messages().getLast();
        assertThat(delivered.template()).isTrue();
        assertThat(delivered.text()).isEqualTo("Your order is ready\n\nHi Sam, your order #2001 is ready for pickup at Sunny Side Bakery. See you soon!\n\nReply STOP to stop these messages");
    }

    @Test
    void refusesATemplateThatIsNotApprovedLikeMeta() throws Exception {
        ResultActions result = sendMessage(BAKERY_NUMBER, BAKERY_TOKEN, templateTo("15550199001", "free_bread", "en_US", null));
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value(132001)).andExpect(jsonPath("$.error.message").value("(#132001) Template name does not exist in the translation"));
    }

    @Test
    void refusesATemplateInALanguageItDoesNotHave() throws Exception {
        sendMessage(BAKERY_NUMBER, BAKERY_TOKEN, templateTo("15550199001", "hello_world", "fr", null)).andExpect(jsonPath("$.error.code").value(132001));
    }

    @Test
    void refusesATemplateWithoutAParameterForEachVariableLikeMeta() throws Exception {
        String oneMissing = templateTo("15550199001", "order_ready", "en_US", "{\"type\":\"body\",\"parameters\":[{\"type\":\"text\",\"text\":\"Sam\"}]}");
        ResultActions result = sendMessage(BAKERY_NUMBER, BAKERY_TOKEN, oneMissing);
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value(132000));
    }

    @Test
    void refusesToSendFromANumberTheTokenCannotSee() throws Exception {
        ResultActions result = sendMessage(BAKERY_NUMBER, GYM_TOKEN, textTo("15550199001", "Hi"));
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value(100)).andExpect(jsonPath("$.error.error_subcode").value(33));
    }

    @Test
    void refusesAMessageWithoutItsMessagingProductLikeMeta() throws Exception {
        ResultActions result = sendMessage(BAKERY_NUMBER, BAKERY_TOKEN, "{\"to\":\"15550199001\",\"type\":\"text\",\"text\":{\"body\":\"Hi\"}}");
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.message").value("(#100) The parameter messaging_product is required."));
    }

    @Test
    @DirtiesContext
    void subscribesTheAppToTheBusinessAccount() throws Exception {
        mockMvc.perform(post("/v27.0/" + BAKERY_WABA + "/subscribed_apps").header("Authorization", BAKERY_TOKEN)).andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        assertThat(businesses.isSubscribed(businesses.getByPhoneNumberId(BAKERY_NUMBER))).isTrue();
    }

    @Test
    void listsEveryTemplateOfTheBusinessAccountLikeMeta() throws Exception {
        ResultActions result = mockMvc.perform(templatesOf(BAKERY_WABA, BAKERY_TOKEN).param("fields", "id,name,language,status,category,components,rejected_reason"));
        result.andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(5)).andExpect(jsonPath("$.paging.next").doesNotExist());
        result.andExpect(jsonPath("$.data[1].name").value("order_ready")).andExpect(jsonPath("$.data[1].language").value("en_US")).andExpect(jsonPath("$.data[1].rejected_reason").value("NONE"));
        result.andExpect(jsonPath("$.data[1].components[1].type").value("BODY")).andExpect(jsonPath("$.data[1].components[1].example.body_text[0][1]").value("#1042"));
        result.andExpect(jsonPath("$.data[4].status").value("REJECTED")).andExpect(jsonPath("$.data[4].rejected_reason").value("PROMOTIONAL"));
    }

    @Test
    void pagesTemplatesWithCursorsLikeMeta() throws Exception {
        ResultActions first = mockMvc.perform(templatesOf(BAKERY_WABA, BAKERY_TOKEN).param("limit", "2"));
        first.andExpect(jsonPath("$.data.length()").value(2)).andExpect(jsonPath("$.paging.next").exists());
        String after = jsonPathOf(first, "$.paging.cursors.after");
        ResultActions second = mockMvc.perform(templatesOf(BAKERY_WABA, BAKERY_TOKEN).param("limit", "2").param("after", after));
        second.andExpect(jsonPath("$.data[0].id").value("1240000000000103")).andExpect(jsonPath("$.paging.next").exists());
        String last = jsonPathOf(second, "$.paging.cursors.after");
        ResultActions third = mockMvc.perform(templatesOf(BAKERY_WABA, BAKERY_TOKEN).param("limit", "2").param("after", last));
        third.andExpect(jsonPath("$.data.length()").value(1)).andExpect(jsonPath("$.paging.next").doesNotExist());
    }

    @Test
    void refusesTemplatesOfABusinessAccountTheTokenCannotSee() throws Exception {
        ResultActions result = mockMvc.perform(templatesOf(BAKERY_WABA, GYM_TOKEN));
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value(100)).andExpect(jsonPath("$.error.error_subcode").value(33));
    }

    private static MockHttpServletRequestBuilder templatesOf(String wabaId, String token) {
        return get("/v27.0/" + wabaId + "/message_templates").header("Authorization", token);
    }

    private static String jsonPathOf(ResultActions result, String path) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), path);
    }

    private ResultActions sendMessage(String phoneNumberId, String token, String body) throws Exception {
        MockHttpServletRequestBuilder request = post("/v27.0/" + phoneNumberId + "/messages").header("Authorization", token).contentType(MediaType.APPLICATION_JSON);
        return mockMvc.perform(request.content(body));
    }

    // A template message as Meta documents it, with no components when component is null
    private static String templateTo(String to, String name, String language, String component) {
        String components = component == null ? "" : ",\"components\":[" + component + "]";
        return """
                {"messaging_product":"whatsapp","recipient_type":"individual","to":"%s","type":"template","template":{"name":"%s","language":{"code":"%s"}%s}}""".formatted(to, name, language, components);
    }

    // The body Hatch's connector sends, as Meta documents it
    private static String textTo(String to, String text) {
        return """
                {"messaging_product":"whatsapp","recipient_type":"individual","to":"%s","type":"text","text":{"body":"%s"}}""".formatted(to, text);
    }
}

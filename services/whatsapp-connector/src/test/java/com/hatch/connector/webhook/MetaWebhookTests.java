package com.hatch.connector.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.connector.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = { "hatch.meta.app-secret=" + MetaWebhookTests.APP_SECRET, "hatch.meta.verify-token=" + MetaWebhookTests.VERIFY_TOKEN })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class MetaWebhookTests {

    static final String APP_SECRET = "test-app-secret";
    static final String VERIFY_TOKEN = "test-verify-token";

    // One incoming text message, shaped like Meta sends it
    private static final String TEXT_MESSAGE = """
            {"object":"whatsapp_business_account","entry":[{"id":"100000000000001","changes":[{"field":"messages","value":{"messaging_product":"whatsapp","metadata":{"display_phone_number":"15550001111","phone_number_id":"100000000000002"},"contacts":[{"profile":{"name":"Sam"},"wa_id":"15550002222"}],"messages":[{"from":"15550002222","id":"wamid.TEST1","timestamp":"1796160000","type":"text","text":{"body":"Do you have this in green?"}}]}}]}]}""";

    private final MockMvc mockMvc;

    MetaWebhookTests(@Autowired MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    void echoesTheChallengeWhenTheVerifyTokenMatches() throws Exception {
        ResultActions result = mockMvc.perform(get("/webhooks/meta").param("hub.mode", "subscribe").param("hub.verify_token", VERIFY_TOKEN).param("hub.challenge", "1158201444"));
        result.andExpect(status().isOk()).andExpect(content().string("1158201444"));
    }

    @Test
    void refusesVerificationWithTheWrongToken() throws Exception {
        ResultActions result = mockMvc.perform(get("/webhooks/meta").param("hub.mode", "subscribe").param("hub.verify_token", "a-guess").param("hub.challenge", "1158201444"));
        result.andExpect(status().isForbidden());
    }

    @Test
    void acceptsAWebhookSignedWithOurAppSecret(CapturedOutput output) throws Exception {
        deliver(TEXT_MESSAGE, signatureOf(TEXT_MESSAGE)).andExpect(status().isOk());
        assertThat(output).contains("Verified webhook: 1 messages, 0 statuses");
    }

    @Test
    void rejectsAWebhookWithAForgedSignature(CapturedOutput output) throws Exception {
        deliver(TEXT_MESSAGE, "sha256=" + "0".repeat(64)).andExpect(status().isUnauthorized());
        assertThat(output).doesNotContain("Verified webhook").contains("Rejected a Meta webhook");
    }

    @Test
    void rejectsAWebhookChangedAfterItWasSigned() throws Exception {
        String changed = TEXT_MESSAGE.replace("in green", "in red");
        deliver(changed, signatureOf(TEXT_MESSAGE)).andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsAWebhookWithoutASignature() throws Exception {
        ResultActions result = mockMvc.perform(post("/webhooks/meta").contentType(MediaType.APPLICATION_JSON).content(TEXT_MESSAGE));
        result.andExpect(status().isUnauthorized());
    }

    private ResultActions deliver(String body, String signature) throws Exception {
        return mockMvc.perform(post("/webhooks/meta").contentType(MediaType.APPLICATION_JSON).header("X-Hub-Signature-256", signature).content(body));
    }

    private static String signatureOf(String body) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }
}

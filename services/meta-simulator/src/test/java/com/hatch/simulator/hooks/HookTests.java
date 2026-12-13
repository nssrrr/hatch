package com.hatch.simulator.hooks;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// A pretend business's system takes Hatch's Webhook calls without a login, like a real one, and the page shows them
@SpringBootTest(properties = { "simulator.app-secret=test-app-secret", "simulator.password=" + HookTests.PASSWORD })
@AutoConfigureMockMvc
class HookTests {

    static final String PASSWORD = "test-password";
    private static final String ORDER = "{\"contact\":{\"name\":\"Sam\",\"phone\":\"+447700900123\"},\"variables\":{\"item\":\"sourdough\"}}";

    private final MockMvc mockMvc;

    HookTests(@Autowired MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    void takesACallWithoutALoginAndAnswersOk() throws Exception {
        mockMvc.perform(post("/hooks/sunny-side-bakery").contentType(MediaType.APPLICATION_JSON).header("X-Hatch-Delivery", "d-1").content(ORDER)).andExpect(status().isOk()).andExpect(content().json("{}"));
    }

    @Test
    void showsTheCallOnThePage() throws Exception {
        mockMvc.perform(post("/hooks/sunny-side-bakery").contentType(MediaType.APPLICATION_JSON).header("X-Hatch-Delivery", "d-2").content(ORDER));
        ResultActions page = pageState();
        page.andExpect(jsonPath("$.hook_calls[0].business_name").value("Sunny Side Bakery"));
        page.andExpect(jsonPath("$.hook_calls[0].headers['X-Hatch-Delivery']").value("d-2"));
        page.andExpect(jsonPath("$.hook_calls[0].body").value(ORDER));
        page.andExpect(jsonPath("$.hook_calls[0].answered_status").value(200));
    }

    @Test
    void givesEachBusinessItsOwnAddress() throws Exception {
        pageState().andExpect(jsonPath("$.businesses[?(@.name == 'Sunny Side Bakery')].hook_path").value(hasItem("/hooks/sunny-side-bakery")));
    }

    @Test
    void answersTheWayThePageSet() throws Exception {
        setAnswer("nest-fitness", "{\"status\": 201, \"body\": \"{\\\"order\\\": {\\\"status\\\": \\\"ready\\\"}}\", \"delay_seconds\": 0}").andExpect(status().isOk());
        mockMvc.perform(post("/hooks/nest-fitness").contentType(MediaType.APPLICATION_JSON).content(ORDER)).andExpect(status().isCreated()).andExpect(content().json("{\"order\": {\"status\": \"ready\"}}"));
        pageState().andExpect(jsonPath("$.businesses[?(@.name == 'Nest Fitness')].hook_answer.status").value(hasItem(201)));
    }

    @Test
    void refusesAnAnswerWithAStatusThatIsntOne() throws Exception {
        setAnswer("sunny-side-bakery", "{\"status\": 42, \"body\": \"{}\", \"delay_seconds\": 0}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value("A status is from 200 to 599, not 42"));
    }

    @Test
    void countsAnAnswersSizeInBytes() throws Exception {
        String accented = "é".repeat(HookController.MAX_BODY_BYTES / 2 + 1);
        setAnswer("sunny-side-bakery", "{\"status\": 200, \"body\": \"" + accented + "\", \"delay_seconds\": 0}").andExpect(status().isBadRequest());
    }

    @Test
    void refusesAWaitLongerThanHalfAMinute() throws Exception {
        setAnswer("sunny-side-bakery", "{\"status\": 200, \"body\": \"{}\", \"delay_seconds\": 31}").andExpect(status().isBadRequest());
    }

    @Test
    void checksASignatureMadeWithThePastedSecret() throws Exception {
        setSecret("nest-fitness", "whsec_right").andExpect(status().isNoContent());
        sendSigned("nest-fitness", "whsec_right");
        pageState().andExpect(jsonPath("$.hook_calls[0].signature").value("MATCHES"));
    }

    @Test
    void flagsASignatureMadeWithAnotherSecret() throws Exception {
        setSecret("nest-fitness", "whsec_right");
        sendSigned("nest-fitness", "whsec_old");
        pageState().andExpect(jsonPath("$.hook_calls[0].signature").value("DOESNT_MATCH"));
    }

    @Test
    void saysSoWhenThereIsNoSecretToCheckWith() throws Exception {
        setSecret("nest-fitness", " ");
        sendSigned("nest-fitness", "whsec_right");
        pageState().andExpect(jsonPath("$.hook_calls[0].signature").value("NO_SECRET"));
    }

    @Test
    void flagsACallWithoutASignature() throws Exception {
        mockMvc.perform(post("/hooks/nest-fitness").contentType(MediaType.APPLICATION_JSON).content(ORDER));
        pageState().andExpect(jsonPath("$.hook_calls[0].signature").value("UNSIGNED"));
    }

    @Test
    void saysASecretIsSetWithoutShowingIt() throws Exception {
        setSecret("sunny-side-bakery", "whsec_hidden");
        ResultActions page = pageState();
        page.andExpect(jsonPath("$.businesses[?(@.name == 'Sunny Side Bakery')].hook_secret_set").value(hasItem(true)));
        page.andExpect(content().string(not(containsString("whsec_hidden"))));
    }

    @Test
    void keepsTheSecretBehindThePassword() throws Exception {
        mockMvc.perform(put("/sim/api/hooks/sunny-side-bakery/secret").contentType(MediaType.APPLICATION_JSON).content("{\"secret\": \"whsec_x\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void keepsTheAnswerBehindThePassword() throws Exception {
        mockMvc.perform(put("/sim/api/hooks/sunny-side-bakery/answer").contentType(MediaType.APPLICATION_JSON).content("{\"status\": 500}")).andExpect(status().isUnauthorized());
    }

    @Test
    void answersNotFoundForABusinessThatIsntThere() throws Exception {
        mockMvc.perform(post("/hooks/nobody").contentType(MediaType.APPLICATION_JSON).content(ORDER)).andExpect(status().isNotFound());
    }

    @Test
    void refusesACallTooBigToBeHatchs() throws Exception {
        String huge = "\"" + "a".repeat(HookController.MAX_BODY_BYTES) + "\"";
        mockMvc.perform(post("/hooks/sunny-side-bakery").contentType(MediaType.APPLICATION_JSON).content(huge)).andExpect(status().is(413));
    }

    private ResultActions setSecret(String hookName, String secret) throws Exception {
        return mockMvc.perform(put("/sim/api/hooks/" + hookName + "/secret").with(httpBasic("hatch", PASSWORD)).contentType(MediaType.APPLICATION_JSON).content("{\"secret\": \"" + secret + "\"}"));
    }

    // Signed the way Hatch's engine signs, worked out here rather than with the simulator's own code
    private void sendSigned(String hookName, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String signature = "sha256=" + HexFormat.of().formatHex(mac.doFinal(ORDER.getBytes(StandardCharsets.UTF_8)));
        mockMvc.perform(post("/hooks/" + hookName).contentType(MediaType.APPLICATION_JSON).header("X-Hatch-Signature-256", signature).content(ORDER));
    }

    private ResultActions pageState() throws Exception {
        return mockMvc.perform(get("/sim/api/state").with(httpBasic("hatch", PASSWORD)));
    }

    private ResultActions setAnswer(String hookName, String answer) throws Exception {
        return mockMvc.perform(put("/sim/api/hooks/" + hookName + "/answer").with(httpBasic("hatch", PASSWORD)).contentType(MediaType.APPLICATION_JSON).content(answer));
    }
}

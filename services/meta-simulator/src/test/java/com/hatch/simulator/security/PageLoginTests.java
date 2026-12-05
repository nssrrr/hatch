package com.hatch.simulator.security;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.simulator.SimulatorProperties;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// The page can send signed webhooks to Hatch, so it's behind a password. The Graph API isn't: it checks tokens, like Meta.
@SpringBootTest(properties = { "simulator.app-secret=test-app-secret", "simulator.password=" + PageLoginTests.PASSWORD })
@AutoConfigureMockMvc
class PageLoginTests {

    static final String PASSWORD = "test-password";

    private final MockMvc mockMvc;

    PageLoginTests(@Autowired MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    void asksForThePasswordBeforeShowingThePage() throws Exception {
        mockMvc.perform(get("/index.html")).andExpect(status().isUnauthorized()).andExpect(header().string("WWW-Authenticate", startsWith("Basic realm=\"Meta simulator\"")));
    }

    @Test
    void refusesTheWrongPassword() throws Exception {
        mockMvc.perform(get("/index.html").with(httpBasic("hatch", "a-guess"))).andExpect(status().isUnauthorized());
    }

    @Test
    void showsThePageWithThePassword() throws Exception {
        mockMvc.perform(get("/index.html").with(httpBasic("hatch", PASSWORD))).andExpect(status().isOk());
    }

    @Test
    void keepsTheAppSecretBehindThePassword() throws Exception {
        mockMvc.perform(get("/sim/api/state")).andExpect(status().isUnauthorized());
        ResultActions signedIn = mockMvc.perform(get("/sim/api/state").with(httpBasic("hatch", PASSWORD)));
        signedIn.andExpect(status().isOk()).andExpect(jsonPath("$.app_secret").value("test-app-secret")).andExpect(jsonPath("$.businesses[0].access_token").value("EAASIMsunnysidebakery0001"));
    }

    @Test
    void refusesToStartWithoutAPassword() {
        SimulatorProperties noPassword = new SimulatorProperties("test-app-secret", "", "http://localhost/webhooks/meta", List.of());
        assertThatThrownBy(() -> new SecurityConfig().pageUser(noPassword)).isInstanceOf(IllegalStateException.class).hasMessageContaining("SIMULATOR_PASSWORD");
    }
}

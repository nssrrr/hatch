package com.hatch.simulator.phone;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// When the simulator can't do its job, the page says why instead of looking like the message went through
class MisconfiguredSimulatorTests {

    private static final String MESSAGE = "{\"phone_number_id\":\"109876543210001\",\"customer_name\":\"Robin Fields\",\"customer_wa_id\":\"15550199001\",\"text\":\"Hi\"}";

    @Nested
    @SpringBootTest(properties = { "simulator.app-secret=", "simulator.password=test-password" })
    @AutoConfigureMockMvc
    class WithoutAnAppSecret {

        private final MockMvc mockMvc;

        WithoutAnAppSecret(@Autowired MockMvc mockMvc) {
            this.mockMvc = mockMvc;
        }

        @Test
        void refusesToSendAndNamesTheMissingSetting() throws Exception {
            subscribeTheBakery(mockMvc);
            send(mockMvc).andExpect(status().isInternalServerError()).andExpect(jsonPath("$.detail").value(containsString("SIMULATOR_APP_SECRET")));
            mockMvc.perform(get("/sim/api/state").with(httpBasic("hatch", "test-password"))).andExpect(jsonPath("$.messages").isEmpty());
        }
    }

    @Nested
    @SpringBootTest(properties = { "simulator.app-secret=test-app-secret", "simulator.password=test-password", "simulator.webhook-url=http://localhost:1/webhooks/meta" })
    @AutoConfigureMockMvc
    class WhenHatchCannotBeReached {

        private final MockMvc mockMvc;

        WhenHatchCannotBeReached(@Autowired MockMvc mockMvc) {
            this.mockMvc = mockMvc;
        }

        @Test
        void logsTheFailedDelivery() throws Exception {
            subscribeTheBakery(mockMvc);
            ResultActions result = send(mockMvc);
            result.andExpect(status().isOk()).andExpect(jsonPath("$.http_status").doesNotExist()).andExpect(jsonPath("$.result").value(startsWith("Couldn't reach http://localhost:1/webhooks/meta")));
        }
    }

    private static void subscribeTheBakery(MockMvc mockMvc) throws Exception {
        mockMvc.perform(post("/v27.0/102030405060701/subscribed_apps").header("Authorization", "Bearer EAASIMsunnysidebakery0001")).andExpect(status().isOk());
    }

    private static ResultActions send(MockMvc mockMvc) throws Exception {
        return mockMvc.perform(post("/sim/api/messages").with(httpBasic("hatch", "test-password")).contentType(MediaType.APPLICATION_JSON).content(MESSAGE));
    }
}

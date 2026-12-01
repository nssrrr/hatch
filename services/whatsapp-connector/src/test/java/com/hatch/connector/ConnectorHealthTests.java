package com.hatch.connector;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ConnectorHealthTests {

    private final MockMvc mockMvc;

    ConnectorHealthTests(@Autowired MockMvc mockMvc) {
        this.mockMvc = mockMvc;
    }

    @Test
    void reportsUpWithDatabaseAndRabbitMq() throws Exception {
        ResultActions health = mockMvc.perform(get("/actuator/health"));
        health.andExpect(status().isOk()).andExpect(jsonPath("$.components.db.status").value("UP")).andExpect(jsonPath("$.components.rabbit.status").value("UP"));
    }
}

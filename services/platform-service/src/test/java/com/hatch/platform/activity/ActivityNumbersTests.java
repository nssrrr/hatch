package com.hatch.platform.activity;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.platform.TestcontainersConfiguration;
import com.hatch.platform.tenancy.WorkspaceTenantResolver;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// The dashboard's quick numbers through the API. Counts and bots go straight into the tables, since the listeners and
// publishing have their own tests.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class ActivityNumbersTests {

    private static final LocalDate TODAY = LocalDate.now(ZoneOffset.UTC);

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;

    ActivityNumbersTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
    }

    @Test
    void countsOnlyTheBotsThatAreLive() throws Exception {
        UUID workspaceId = newWorkspace();
        bot(workspaceId, "Welcome Bot", 3);
        bot(workspaceId, "Menu Bot", 1);
        bot(workspaceId, "Draft Bot", null);
        numbersOf(workspaceId).andExpect(jsonPath("$.liveFlows").value(2));
    }

    @Test
    void addsUpTheLastSevenDaysIncludingToday() throws Exception {
        UUID workspaceId = newWorkspace();
        counts(workspaceId, TODAY, 5, 2);
        counts(workspaceId, TODAY.minusDays(6), 3, 1);
        counts(workspaceId, TODAY.minusDays(7), 100, 50);
        ResultActions numbers = numbersOf(workspaceId);
        numbers.andExpect(jsonPath("$.messagesReceived").value(8));
        numbers.andExpect(jsonPath("$.runsCompleted").value(3));
        numbers.andExpect(jsonPath("$.since").value(TODAY.minusDays(6).toString()));
    }

    @Test
    void showsZerosForANewWorkspace() throws Exception {
        UUID workspaceId = newWorkspace();
        ResultActions numbers = numbersOf(workspaceId);
        numbers.andExpect(jsonPath("$.liveFlows").value(0));
        numbers.andExpect(jsonPath("$.messagesReceived").value(0));
        numbers.andExpect(jsonPath("$.runsCompleted").value(0));
    }

    @Test
    void keepsAnotherWorkspacesNumbersOut() throws Exception {
        UUID ours = newWorkspace();
        UUID theirs = newWorkspace();
        bot(theirs, "Their Bot", 1);
        counts(theirs, TODAY, 40, 20);
        ResultActions numbers = numbersOf(ours);
        numbers.andExpect(jsonPath("$.liveFlows").value(0));
        numbers.andExpect(jsonPath("$.messagesReceived").value(0));
    }

    private UUID newWorkspace() {
        UUID workspaceId = UUID.randomUUID();
        jdbc.update("INSERT INTO workspaces (id, name, created_at) VALUES (?, ?, now())", workspaceId, "Test workspace");
        return workspaceId;
    }

    private void bot(UUID workspaceId, String name, Integer liveVersion) {
        jdbc.update("INSERT INTO flows (id, workspace_id, name, definition, live_version, created_at, updated_at) VALUES (?, ?, ?, '{}'::jsonb, ?, now(), now())", UUID.randomUUID(), workspaceId, name, liveVersion);
    }

    private void counts(UUID workspaceId, LocalDate day, int messagesReceived, int runsCompleted) {
        jdbc.update("INSERT INTO activity_counts (id, workspace_id, day, messages_received, runs_completed) VALUES (?, ?, ?, ?, ?)", UUID.randomUUID(), workspaceId, day, messagesReceived, runsCompleted);
    }

    private ResultActions numbersOf(UUID workspaceId) throws Exception {
        return mockMvc.perform(get("/api/activity/numbers").with(jwt()).header(WorkspaceTenantResolver.WORKSPACE_HEADER, workspaceId.toString())).andExpect(status().isOk());
    }
}

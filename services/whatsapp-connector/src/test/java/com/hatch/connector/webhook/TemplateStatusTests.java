package com.hatch.connector.webhook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.hatch.connector.TestcontainersConfiguration;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Meta's template status webhooks. Numbers and templates are stored straight in the database: syncing has its own
// tests. Same properties as MetaWebhookTests, so they share one Spring context.
@SpringBootTest(properties = { "hatch.meta.app-secret=" + MetaWebhookTests.APP_SECRET, "hatch.meta.verify-token=" + MetaWebhookTests.VERIFY_TOKEN })
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class TemplateStatusTests {

    private static final long AT_SECONDS = 1796160000;

    private final MockMvc mockMvc;
    private final JdbcTemplate jdbc;

    TemplateStatusTests(@Autowired MockMvc mockMvc, @Autowired JdbcTemplate jdbc) {
        this.mockMvc = mockMvc;
        this.jdbc = jdbc;
    }

    @Test
    void showsARejectionWithMetasReason() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        String templateId = syncedTemplate(ours, wabaId, "PENDING", null);
        deliver(statusWebhook(wabaId, templateId, "REJECTED", "INVALID_FORMAT", AT_SECONDS)).andExpect(status().isOk());
        assertThat(stored(ours, templateId)).isEqualTo(new Stored("REJECTED", "INVALID_FORMAT", Instant.ofEpochSecond(AT_SECONDS)));
    }

    @Test
    void clearsTheReasonWhenARejectedTemplateIsApproved() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        String templateId = syncedTemplate(ours, wabaId, "REJECTED", "PROMOTIONAL");
        deliver(statusWebhook(wabaId, templateId, "APPROVED", "NONE", AT_SECONDS)).andExpect(status().isOk());
        assertThat(stored(ours, templateId)).isEqualTo(new Stored("APPROVED", null, Instant.ofEpochSecond(AT_SECONDS)));
    }

    @Test
    void showsAReinstatedTemplateAsApproved() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        String templateId = syncedTemplate(ours, wabaId, "PAUSED", null);
        deliver(statusWebhook(wabaId, templateId, "REINSTATED", "NONE", AT_SECONDS)).andExpect(status().isOk());
        assertThat(stored(ours, templateId).status()).isEqualTo("APPROVED");
    }

    @Test
    void keepsAFlaggedTemplateApprovedBecauseItCanStillBeSent() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        String templateId = syncedTemplate(ours, wabaId, "APPROVED", null);
        deliver(statusWebhook(wabaId, templateId, "FLAGGED", "NONE", AT_SECONDS)).andExpect(status().isOk());
        assertThat(stored(ours, templateId).status()).isEqualTo("APPROVED");
    }

    @Test
    void ignoresAStatusOlderThanTheOneShown() throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        String templateId = syncedTemplate(ours, wabaId, "PENDING", null);
        deliver(statusWebhook(wabaId, templateId, "APPROVED", "NONE", AT_SECONDS + 60)).andExpect(status().isOk());
        deliver(statusWebhook(wabaId, templateId, "REJECTED", "SCAM", AT_SECONDS)).andExpect(status().isOk());
        assertThat(stored(ours, templateId)).isEqualTo(new Stored("APPROVED", null, Instant.ofEpochSecond(AT_SECONDS + 60)));
    }

    @Test
    void updatesEveryWorkspaceWithANumberFromTheBusinessAccount() throws Exception {
        UUID ours = UUID.randomUUID();
        UUID alsoOurs = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        connectedNumber(alsoOurs, wabaId);
        String templateId = syncedTemplate(ours, wabaId, "PENDING", null);
        syncedTemplate(alsoOurs, wabaId, templateId, "PENDING", null);
        deliver(statusWebhook(wabaId, templateId, "APPROVED", "NONE", AT_SECONDS)).andExpect(status().isOk());
        assertThat(stored(ours, templateId).status()).isEqualTo("APPROVED");
        assertThat(stored(alsoOurs, templateId).status()).isEqualTo("APPROVED");
    }

    @Test
    void leavesATemplateThatIsNotSyncedYetToTheNextSync(CapturedOutput output) throws Exception {
        UUID ours = UUID.randomUUID();
        String wabaId = connectedBusinessAccount(ours);
        String templateId = randomId();
        deliver(statusWebhook(wabaId, templateId, "APPROVED", "NONE", AT_SECONDS)).andExpect(status().isOk());
        assertThat(templatesWithMetaId(templateId)).isZero();
        assertThat(output).contains("Skipped status APPROVED of template " + templateId);
    }

    @Test
    void dropsAStatusForABusinessAccountNoWorkspaceConnected(CapturedOutput output) throws Exception {
        String wabaId = randomId();
        deliver(statusWebhook(wabaId, randomId(), "APPROVED", "NONE", AT_SECONDS)).andExpect(status().isOk());
        assertThat(output).contains("no workspace has a number from WhatsApp Business Account " + wabaId);
    }

    private record Stored(String status, String rejectedReason, Instant statusChangedAt) {
    }

    private String connectedBusinessAccount(UUID workspaceId) {
        String wabaId = randomId();
        connectedNumber(workspaceId, wabaId);
        return wabaId;
    }

    private void connectedNumber(UUID workspaceId, String wabaId) {
        jdbc.update("INSERT INTO whatsapp_accounts (id, workspace_id, phone_number_id, waba_id, display_number, verified_name, access_token_encrypted, connected_at) VALUES (?, ?, ?, ?, '+1 555-000-1111', 'Test Shop', 'not-a-token', now())", UUID.randomUUID(), workspaceId, randomId(), wabaId);
    }

    private String syncedTemplate(UUID workspaceId, String wabaId, String status, String rejectedReason) {
        String templateId = randomId();
        syncedTemplate(workspaceId, wabaId, templateId, status, rejectedReason);
        return templateId;
    }

    private void syncedTemplate(UUID workspaceId, String wabaId, String templateId, String status, String rejectedReason) {
        jdbc.update("INSERT INTO templates (id, workspace_id, waba_id, meta_template_id, name, language, category, status, rejected_reason, components, synced_at) VALUES (?, ?, ?, ?, 'order_ready', 'en_US', 'UTILITY', ?, ?, '[]'::jsonb, now())", UUID.randomUUID(), workspaceId, wabaId, templateId, status, rejectedReason);
    }

    private Stored stored(UUID workspaceId, String templateId) {
        String sql = "SELECT status, rejected_reason, status_changed_at FROM templates WHERE workspace_id = ? AND meta_template_id = ?";
        List<Stored> found = jdbc.query(sql, (row, number) -> storedFrom(row), workspaceId, templateId);
        assertThat(found).hasSize(1);
        return found.getFirst();
    }

    // status_changed_at stays null until a status webhook changes the template
    private static Stored storedFrom(ResultSet row) throws SQLException {
        Timestamp changedAt = row.getTimestamp("status_changed_at");
        return new Stored(row.getString("status"), row.getString("rejected_reason"), changedAt == null ? null : changedAt.toInstant());
    }

    private int templatesWithMetaId(String templateId) {
        return jdbc.queryForObject("SELECT count(*) FROM templates WHERE meta_template_id = ?", Integer.class, templateId);
    }

    private ResultActions deliver(String body) throws Exception {
        return mockMvc.perform(post("/webhooks/meta").contentType(MediaType.APPLICATION_JSON).header("X-Hub-Signature-256", signatureOf(body)).content(body));
    }

    // As Meta sends it: the template's ID is a number here, and the entry carries the time of the change
    private static String statusWebhook(String wabaId, String templateId, String event, String reason, long atSeconds) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"%s","time":%d,"changes":[{"value":{"event":"%s","message_template_id":%s,"message_template_name":"order_ready","message_template_language":"en_US","reason":"%s"},"field":"message_template_status_update"}]}]}""".formatted(wabaId, atSeconds, event, templateId, reason);
    }

    private static String randomId() {
        return String.valueOf(ThreadLocalRandom.current().nextLong(100_000_000_000_000L, 1_000_000_000_000_000L));
    }

    private static String signatureOf(String body) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(MetaWebhookTests.APP_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "sha256=" + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
    }
}

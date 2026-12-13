package com.hatch.connector.template;

import static org.assertj.core.api.Assertions.assertThat;

import com.hatch.connector.meta.MetaTemplate;
import java.time.Instant;
import org.junit.jupiter.api.Test;

// A template's status comes from two places: a sync, and Meta's status webhooks, which can arrive late. Whichever is
// newer wins.
class TemplateStatusChangeTests {

    private static final Instant FIRST_SYNC = Instant.parse("2026-12-12T10:00:00Z");
    private static final Instant WEBHOOK_SENT = Instant.parse("2026-12-12T10:05:00Z");
    private static final Instant SECOND_SYNC = Instant.parse("2026-12-12T10:10:00Z");
    private static final Instant LATER = Instant.parse("2026-12-12T10:20:00Z");

    @Test
    void ignoresAWebhookOlderThanTheSyncThatChangedTheStatus() {
        Template template = Template.fromMeta("waba-1", metaTemplate("PENDING"), "[]", FIRST_SYNC);
        template.syncedFrom(metaTemplate("APPROVED"), "[]", SECOND_SYNC);
        boolean applied = template.changeStatus("REJECTED", "PROMOTIONAL", WEBHOOK_SENT);
        assertThat(applied).isFalse();
        assertThat(template.getStatus()).isEqualTo("APPROVED");
    }

    @Test
    void appliesAWebhookNewerThanTheSync() {
        Template template = Template.fromMeta("waba-1", metaTemplate("PENDING"), "[]", FIRST_SYNC);
        template.syncedFrom(metaTemplate("APPROVED"), "[]", SECOND_SYNC);
        boolean applied = template.changeStatus("PAUSED", null, LATER);
        assertThat(applied).isTrue();
        assertThat(template.getStatus()).isEqualTo("PAUSED");
    }

    @Test
    void appliesAWebhookWhenTheSyncDidNotChangeTheStatus() {
        Template template = Template.fromMeta("waba-1", metaTemplate("PENDING"), "[]", FIRST_SYNC);
        template.syncedFrom(metaTemplate("PENDING"), "[]", SECOND_SYNC);
        boolean applied = template.changeStatus("APPROVED", null, WEBHOOK_SENT);
        assertThat(applied).isTrue();
        assertThat(template.getStatus()).isEqualTo("APPROVED");
    }

    private static MetaTemplate metaTemplate(String status) {
        return new MetaTemplate("1001", "order_ready", "en_US", status, "UTILITY", "NONE", null);
    }
}

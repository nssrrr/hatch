package com.hatch.connector.template;

import com.hatch.connector.meta.MetaTemplate;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

// A message template of one of the workspace's WhatsApp Business Accounts, as Meta last described it. components holds
// Meta's own JSON. Meta says rejected_reason "NONE" for a template that isn't rejected; here that's null.
@Entity
@Table(name = "templates")
class Template {

    static final String APPROVED = "APPROVED";
    // Meta's rejected_reason for a template that isn't rejected
    static final String NO_REASON = "NONE";

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private String wabaId;
    private String metaTemplateId;
    private String name;
    private String language;
    private String category;
    private String status;
    private String rejectedReason;

    @JdbcTypeCode(SqlTypes.JSON)
    private String components;

    private Instant syncedAt;
    // When the status last changed, as far as Hatch knows: Meta's time from a status webhook, or the time of the sync that
    // saw it change. Null for a row stored before syncs set it.
    private Instant statusChangedAt;

    protected Template() {
    }

    private Template(String wabaId, String metaTemplateId) {
        this.id = UUID.randomUUID();
        this.wabaId = wabaId;
        this.metaTemplateId = metaTemplateId;
    }

    static Template fromMeta(String wabaId, MetaTemplate meta, String components, Instant now) {
        Template template = new Template(wabaId, meta.id());
        template.syncedFrom(meta, components, now);
        return template;
    }

    void syncedFrom(MetaTemplate meta, String components, Instant now) {
        // The sync saw the status as it is now, so a webhook Meta sent before this can only be older news
        if (!Objects.equals(status, meta.status())) this.statusChangedAt = now;
        this.name = meta.name();
        this.language = meta.language();
        this.category = meta.category();
        this.status = meta.status();
        this.rejectedReason = reasonOf(meta);
        this.components = components;
        this.syncedAt = now;
    }

    // From a status webhook. Meta doesn't promise to deliver them in order, so a change older than the last one applied
    // is ignored. Returns whether it was applied.
    boolean changeStatus(String newStatus, String newRejectedReason, Instant changedAt) {
        if (statusChangedAt != null && changedAt.isBefore(statusChangedAt)) return false;
        this.status = newStatus;
        this.rejectedReason = newRejectedReason;
        this.statusChangedAt = changedAt;
        return true;
    }

    // Everything but the components, which are compared as JSON
    boolean differsFrom(MetaTemplate meta) {
        if (!Objects.equals(name, meta.name()) || !Objects.equals(language, meta.language())) return true;
        if (!Objects.equals(category, meta.category()) || !Objects.equals(status, meta.status())) return true;
        return !Objects.equals(rejectedReason, reasonOf(meta));
    }

    private static String reasonOf(MetaTemplate meta) {
        return NO_REASON.equals(meta.rejectedReason()) ? null : meta.rejectedReason();
    }

    UUID getId() {
        return id;
    }

    String getWabaId() {
        return wabaId;
    }

    String getMetaTemplateId() {
        return metaTemplateId;
    }

    String getName() {
        return name;
    }

    String getLanguage() {
        return language;
    }

    String getCategory() {
        return category;
    }

    String getStatus() {
        return status;
    }

    String getRejectedReason() {
        return rejectedReason;
    }

    String getComponents() {
        return components;
    }

    Instant getSyncedAt() {
        return syncedAt;
    }
}

package com.hatch.connector.template;

import java.time.Instant;

// A template's new status, from Meta's message_template_status_update webhook. at is when Meta changed it.
// rejectedReason is only there for a rejection, and never Meta's "NONE".
public record TemplateStatusUpdate(String wabaId, String metaTemplateId, String status, String rejectedReason, Instant at) {

    private static final String APPROVED = "APPROVED";
    private static final String REJECTED = "REJECTED";
    // A paused or disabled template that Meta approves again
    private static final String REINSTATED = "REINSTATED";
    private static final String NO_REASON = "NONE";

    // Meta's event names the new status, so it's stored as it is, except REINSTATED, which means approved again
    public static TemplateStatusUpdate from(String wabaId, String metaTemplateId, String event, String reason, Instant at) {
        String status = REINSTATED.equals(event) ? APPROVED : event;
        boolean rejectedForAReason = REJECTED.equals(status) && reason != null && !NO_REASON.equals(reason);
        return new TemplateStatusUpdate(wabaId, metaTemplateId, status, rejectedForAReason ? reason : null, at);
    }
}

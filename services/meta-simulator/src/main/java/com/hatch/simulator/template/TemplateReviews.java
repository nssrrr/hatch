package com.hatch.simulator.template;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.business.Businesses;
import com.hatch.simulator.business.Template;
import com.hatch.simulator.webhook.Delivery;
import com.hatch.simulator.webhook.WebhookPayload;
import com.hatch.simulator.webhook.WebhookSender;
import java.time.Instant;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

// Meta's side of a template's life, played from the simulator's page: reviewing one (approved, rejected with a reason,
// or paused) and submitting a new one. Each review reaches Hatch as a message_template_status_update webhook, as with
// Meta. A submission sends nothing, so Hatch only sees a new template after its next sync.
@Component
public class TemplateReviews {

    // What the page can do to a template. Meta has more (disabled, flagged, in appeal…), and Hatch shows those as they come.
    private static final Set<String> REVIEW_OUTCOMES = Set.of("APPROVED", Template.REJECTED, "PAUSED");
    private static final Set<String> CATEGORIES = Set.of("UTILITY", "MARKETING", "AUTHENTICATION");
    private static final Pattern NAME = Pattern.compile("[a-z0-9_]{1,512}");

    private final Businesses businesses;
    private final Templates templates;
    private final WebhookSender webhooks;

    TemplateReviews(Businesses businesses, Templates templates, WebhookSender webhooks) {
        this.businesses = businesses;
        this.templates = templates;
        this.webhooks = webhooks;
    }

    public Delivery review(String templateId, String status, String rejectedReason) {
        if (!REVIEW_OUTCOMES.contains(status)) throw new IllegalArgumentException("A review approves, rejects or pauses a template, not " + status);
        String reason = reasonFor(status, rejectedReason);
        Business owner = templates.ownerOf(templateId);
        Template reviewed = templates.changeStatus(owner, templateId, status, reason);
        return webhooks.deliver(owner, templateId, WebhookPayload.templateStatus(owner, reviewed, Instant.now()));
    }

    public Template submit(String wabaId, String name, String language, String category, String body) {
        Business owner = businesses.getByWabaId(wabaId);
        if (name == null || !NAME.matcher(name).matches()) throw new IllegalArgumentException("A template's name is lowercase letters, digits and underscores, like order_ready");
        if (language == null || language.isBlank()) throw new IllegalArgumentException("A template needs a language, like en_US");
        if (!CATEGORIES.contains(category)) throw new IllegalArgumentException("A template's category is UTILITY, MARKETING or AUTHENTICATION");
        if (body == null || body.isBlank()) throw new IllegalArgumentException("A template needs a body: the message the customer reads");
        return templates.add(owner, name, language.trim(), category, body.trim());
    }

    // Meta only gives a reason with a rejection. Any other status comes with NONE.
    private static String reasonFor(String status, String rejectedReason) {
        if (!Template.REJECTED.equals(status)) return Template.NO_REASON;
        if (rejectedReason == null || rejectedReason.isBlank()) throw new IllegalArgumentException("A rejection needs a reason, like PROMOTIONAL or INVALID_FORMAT");
        return rejectedReason;
    }
}

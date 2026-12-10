package com.hatch.connector.webhook;

import com.hatch.connector.meta.MetaProperties;
import com.hatch.connector.template.TemplateStatusUpdate;
import com.hatch.connector.template.TemplateStatuses;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
class MetaWebhookService {

    private static final Logger log = LoggerFactory.getLogger(MetaWebhookService.class);

    private final MetaProperties meta;
    private final JsonMapper jsonMapper;
    private final IncomingMessageService incomingMessages;
    private final StatusUpdateService statusUpdates;
    private final TemplateStatuses templateStatuses;

    MetaWebhookService(MetaProperties meta, JsonMapper jsonMapper, IncomingMessageService incomingMessages, StatusUpdateService statusUpdates, TemplateStatuses templateStatuses) {
        this.meta = meta;
        this.jsonMapper = jsonMapper;
        this.incomingMessages = incomingMessages;
        this.statusUpdates = statusUpdates;
        this.templateStatuses = templateStatuses;
    }

    // Meta's one-time check when the callback URL is saved in the app dashboard
    boolean acceptsSubscription(String mode, String verifyToken) {
        if (meta.verifyToken().isBlank()) throw new IllegalStateException("META_VERIFY_TOKEN is not set, so Meta's webhook verification can't succeed");
        if (!"subscribe".equals(mode)) return false;
        return MessageDigest.isEqual(meta.verifyToken().getBytes(StandardCharsets.UTF_8), verifyToken.getBytes(StandardCharsets.UTF_8));
    }

    // Only called after the signature checked out. The work per item is a lookup or two, maybe an insert, and a publish,
    // so Meta still gets its answer in milliseconds.
    void handle(byte[] body) {
        MetaWebhook webhook = jsonMapper.readValue(body, MetaWebhook.class);
        List<TemplateStatusUpdate> templateUpdates = webhook.templateStatusUpdates();
        log.info("Verified webhook: {} messages, {} statuses, {} template statuses", webhook.messageCount(), webhook.statusCount(), templateUpdates.size());
        for (IncomingMessage message : webhook.incomingMessages()) {
            incomingMessages.receive(message);
        }
        for (StatusUpdate update : webhook.statusUpdates()) {
            statusUpdates.update(update);
        }
        for (TemplateStatusUpdate update : templateUpdates) {
            templateStatuses.update(update);
        }
    }
}

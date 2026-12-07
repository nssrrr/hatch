package com.hatch.connector.webhook;

import com.hatch.connector.meta.MetaProperties;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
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

    MetaWebhookService(MetaProperties meta, JsonMapper jsonMapper, IncomingMessageService incomingMessages, StatusUpdateService statusUpdates) {
        this.meta = meta;
        this.jsonMapper = jsonMapper;
        this.incomingMessages = incomingMessages;
        this.statusUpdates = statusUpdates;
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
        log.info("Verified webhook: {} messages, {} statuses", webhook.messageCount(), webhook.statusCount());
        for (IncomingMessage message : webhook.incomingMessages()) {
            incomingMessages.receive(message);
        }
        for (StatusUpdate update : webhook.statusUpdates()) {
            statusUpdates.update(update);
        }
    }
}

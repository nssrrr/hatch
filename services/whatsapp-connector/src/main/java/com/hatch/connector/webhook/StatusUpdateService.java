package com.hatch.connector.webhook;

import com.hatch.connector.account.NumberOwners;
import com.hatch.connector.messaging.MessagingConfig;
import com.hatch.connector.sending.SentMessages;
import com.hatch.connector.tenancy.WorkspaceScope;
import com.hatch.events.MessageStatus;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

// Turns a verified status webhook into message.status for the workspace that owns the number. No dedupe: the inbox only
// ever moves a status forward, so a duplicate changes nothing.
@Service
class StatusUpdateService {

    private static final Logger log = LoggerFactory.getLogger(StatusUpdateService.class);

    // Meta also has statuses Hatch doesn't show, like "deleted" and "warning"
    private static final Map<String, MessageStatus.Status> TRACKED = Map.of("sent", MessageStatus.Status.SENT, "delivered", MessageStatus.Status.DELIVERED, "read", MessageStatus.Status.READ, "failed", MessageStatus.Status.FAILED);
    private static final String NO_REASON = "WhatsApp didn't say why.";

    private final NumberOwners numberOwners;
    private final SentMessages sentMessages;
    private final RabbitTemplate events;

    StatusUpdateService(NumberOwners numberOwners, SentMessages sentMessages, RabbitTemplate events) {
        this.numberOwners = numberOwners;
        this.sentMessages = sentMessages;
        this.events = events;
    }

    void update(StatusUpdate update) {
        MessageStatus.Status status = TRACKED.get(update.status());
        if (status == null) {
            log.info("Ignored status {} of {}: Hatch doesn't track it", update.status(), update.wamid());
            return;
        }
        Optional<UUID> workspaceId = numberOwners.workspaceOf(update.phoneNumberId());
        if (workspaceId.isEmpty()) {
            log.warn("Dropped status {} of {}: no workspace has connected phone number ID {}", update.status(), update.wamid(), update.phoneNumberId());
            return;
        }
        WorkspaceScope.run(workspaceId.get(), () -> publish(update, status, workspaceId.get()));
    }

    // A wamid we never stored is a message sent outside Hatch, from the same number. In theory it could also be ours, with
    // the status overtaking the commit that stored its wamid, but Meta reports statuses seconds after a send and the
    // commit follows Meta's answer within milliseconds. Dropping it costs a tick at most; Meta's retries would loop.
    private void publish(StatusUpdate update, MessageStatus.Status status, UUID workspaceId) {
        Optional<UUID> messageId = sentMessages.messageIdOf(update.wamid());
        if (messageId.isEmpty()) {
            log.warn("Dropped status {} of {}: Hatch didn't send a message with that wamid", update.status(), update.wamid());
            return;
        }
        String reason = status == MessageStatus.Status.FAILED ? reasonOf(update) : null;
        MessageStatus event = new MessageStatus(UUID.randomUUID(), workspaceId, Instant.now(), messageId.get(), update.wamid(), status, reason, update.at());
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageStatus.ROUTING_KEY, event);
        log.info("Published status {} of message {}", status, messageId.get());
    }

    private static String reasonOf(StatusUpdate update) {
        return update.reason() == null ? NO_REASON : update.reason();
    }
}

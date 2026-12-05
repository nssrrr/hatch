package com.hatch.connector.webhook;

import com.hatch.connector.account.NumberOwners;
import com.hatch.connector.messaging.MessagingConfig;
import com.hatch.events.MessageReceived;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Turns a verified incoming message into message.received for the workspace that owns the number
@Service
class IncomingMessageService {

    private static final Logger log = LoggerFactory.getLogger(IncomingMessageService.class);

    private final NumberOwners numberOwners;
    private final ProcessedMessages processedMessages;
    private final RabbitTemplate events;

    IncomingMessageService(NumberOwners numberOwners, ProcessedMessages processedMessages, RabbitTemplate events) {
        this.numberOwners = numberOwners;
        this.processedMessages = processedMessages;
        this.events = events;
    }

    // One transaction per message. If publishing fails, the dedupe mark rolls back too, the webhook answers 500 and Meta
    // sends it again. If the commit fails after publishing, Meta's retry publishes it twice, and consumers dedupe by wamid.
    @Transactional
    void receive(IncomingMessage message) {
        Optional<UUID> workspaceId = numberOwners.workspaceOf(message.phoneNumberId());
        if (workspaceId.isEmpty()) {
            log.warn("Dropped message {}: no workspace has connected phone number ID {}", message.wamid(), message.phoneNumberId());
            return;
        }
        if (!processedMessages.markProcessed(message.wamid())) {
            log.info("Skipped message {}: already received", message.wamid());
            return;
        }
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageReceived.ROUTING_KEY, message.toEvent(workspaceId.get()));
        log.info("Published message {} for workspace {}", message.wamid(), workspaceId.get());
    }
}

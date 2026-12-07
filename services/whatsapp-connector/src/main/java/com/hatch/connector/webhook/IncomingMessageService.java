package com.hatch.connector.webhook;

import com.hatch.connector.account.NumberOwners;
import com.hatch.connector.messaging.MessagingConfig;
import com.hatch.connector.tenancy.WorkspaceScope;
import com.hatch.connector.window.CustomerWindows;
import com.hatch.events.MessageReceived;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

// Turns a verified incoming message into message.received for the workspace that owns the number, and moves that
// customer's 24-hour window forward
@Service
class IncomingMessageService {

    private static final Logger log = LoggerFactory.getLogger(IncomingMessageService.class);

    private final NumberOwners numberOwners;
    private final ProcessedMessages processedMessages;
    private final CustomerWindows customerWindows;
    private final TransactionTemplate transaction;
    private final RabbitTemplate events;

    IncomingMessageService(NumberOwners numberOwners, ProcessedMessages processedMessages, CustomerWindows customerWindows, TransactionTemplate transaction, RabbitTemplate events) {
        this.numberOwners = numberOwners;
        this.processedMessages = processedMessages;
        this.customerWindows = customerWindows;
        this.transaction = transaction;
        this.events = events;
    }

    void receive(IncomingMessage message) {
        Optional<UUID> workspaceId = numberOwners.workspaceOf(message.phoneNumberId());
        if (workspaceId.isEmpty()) {
            log.warn("Dropped message {}: no workspace has connected phone number ID {}", message.wamid(), message.phoneNumberId());
            return;
        }
        WorkspaceScope.run(workspaceId.get(), () -> receiveIn(workspaceId.get(), message));
    }

    // One transaction per message, opened inside the workspace scope because Hibernate asks for the workspace when the
    // session opens. If publishing fails, the dedupe mark and the window roll back too, the webhook answers 500 and Meta
    // sends it again. If the commit fails after publishing, Meta's retry publishes it twice, and consumers dedupe by wamid.
    private void receiveIn(UUID workspaceId, IncomingMessage message) {
        transaction.executeWithoutResult((status) -> receiveOnce(workspaceId, message));
    }

    private void receiveOnce(UUID workspaceId, IncomingMessage message) {
        if (!processedMessages.markProcessed(message.wamid())) {
            log.info("Skipped message {}: already received", message.wamid());
            return;
        }
        customerWindows.customerWrote(message.phoneNumberId(), message.contactWaId(), message.sentAt());
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageReceived.ROUTING_KEY, message.toEvent(workspaceId));
        log.info("Published message {} for workspace {}", message.wamid(), workspaceId);
    }
}

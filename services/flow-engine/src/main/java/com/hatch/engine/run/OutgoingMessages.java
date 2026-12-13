package com.hatch.engine.run;

import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

// The bot's messages to the customer, sent from the number they wrote to, through message.send like an agent's reply.
// The message ID comes from the customer's message, the node and its step number in the run, so handling the same message
// again gives the same IDs, and the connector sends each one at most once.
@Component
class OutgoingMessages {

    private static final Logger log = LoggerFactory.getLogger(OutgoingMessages.class);

    private final RabbitTemplate events;

    OutgoingMessages(RabbitTemplate events) {
        this.events = events;
    }

    void send(MessageReceived received, String nodeId, int stepNumber, String text) {
        publish(received, nodeId, stepNumber, "text", text, null, null);
    }

    // text is the template's body filled in, for the chat
    void sendTemplate(MessageReceived received, String nodeId, int stepNumber, String text, MessageSend.Template template) {
        publish(received, nodeId, stepNumber, "template", text, template, null);
    }

    // text is what the customer reads above the choices
    void sendInteractive(MessageReceived received, String nodeId, int stepNumber, String text, MessageSend.Interactive interactive) {
        publish(received, nodeId, stepNumber, "interactive", text, null, interactive);
    }

    private void publish(MessageReceived received, String nodeId, int stepNumber, String type, String text, MessageSend.Template template, MessageSend.Interactive interactive) {
        UUID messageId = messageIdFor(received.wamid(), nodeId, stepNumber);
        MessageSend send = new MessageSend(UUID.randomUUID(), received.workspaceId(), Instant.now(), messageId, received.phoneNumberId(), received.contactWaId(), type, text, MessageSend.Sender.BOT, template, interactive);
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageSend.ROUTING_KEY, send);
        log.info("Step {} answered message {} with message {}", nodeId, received.wamid(), messageId);
    }

    static UUID messageIdFor(String wamid, String nodeId, int stepNumber) {
        return UUID.nameUUIDFromBytes((wamid + "|" + nodeId + "|" + stepNumber).getBytes(StandardCharsets.UTF_8));
    }
}

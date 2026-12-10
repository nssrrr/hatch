package com.hatch.engine.run;

import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.events.flow.SendMessageNode;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

// Sends the step's text to the customer, from the number they wrote to, through message.send like an agent's reply.
// The message ID comes from the customer's message, the step and its place in the run, so handling the same message
// again gives the same IDs, and the connector sends each one at most once.
@Component
class SendMessageStep {

    private static final Logger log = LoggerFactory.getLogger(SendMessageStep.class);

    private final RabbitTemplate events;

    SendMessageStep(RabbitTemplate events) {
        this.events = events;
    }

    // Returns the output the run leaves by
    String run(SendMessageNode node, MessageReceived trigger, int step) {
        UUID messageId = messageIdFor(trigger.wamid(), node.id(), step);
        String text = MessageText.render(node.text(), trigger.contactName(), trigger.contactWaId());
        MessageSend send = new MessageSend(UUID.randomUUID(), trigger.workspaceId(), Instant.now(), messageId, trigger.phoneNumberId(), trigger.contactWaId(), "text", text);
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, MessageSend.ROUTING_KEY, send);
        log.info("Step {} answered message {} with message {}", node.id(), trigger.wamid(), messageId);
        return FlowRunner.NEXT;
    }

    static UUID messageIdFor(String wamid, String nodeId, int step) {
        return UUID.nameUUIDFromBytes((wamid + "|" + nodeId + "|" + step).getBytes(StandardCharsets.UTF_8));
    }
}

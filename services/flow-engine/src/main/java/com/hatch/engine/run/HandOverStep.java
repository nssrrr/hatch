package com.hatch.engine.run;

import com.hatch.engine.flow.PublishedFlow;
import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.engine.pause.PausedConversations;
import com.hatch.events.ConversationHandedOver;
import com.hatch.events.MessageReceived;
import com.hatch.events.flow.HandOverNode;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

// Runs a Hand over node: bots go quiet in this chat, then conversation.handed_over tells the inbox. Paused here, in the
// run's own transaction, so the customer's next message finds the chat paused even if the inbox hasn't heard yet.
@Component
class HandOverStep {

    // No line can leave a Hand over (platform-service's FlowChecker), so the run ends here
    static final String END = "end";

    private static final Logger log = LoggerFactory.getLogger(HandOverStep.class);

    private final PausedConversations pausedConversations;
    private final RabbitTemplate events;

    HandOverStep(PausedConversations pausedConversations, RabbitTemplate events) {
        this.pausedConversations = pausedConversations;
        this.events = events;
    }

    String run(HandOverNode node, FlowRun run, PublishedFlow flow, MessageReceived received) {
        String note = MessageText.render(node.note(), received.contactName(), received.contactWaId(), run.getVariables());
        Instant now = Instant.now();
        pausedConversations.pause(received.phoneNumberId(), received.contactWaId(), now);
        ConversationHandedOver handedOver = new ConversationHandedOver(UUID.randomUUID(), received.workspaceId(), now, received.phoneNumberId(), received.contactWaId(), flow.flowId(), flow.name(), note);
        events.convertAndSend(MessagingConfig.EVENTS_EXCHANGE, ConversationHandedOver.ROUTING_KEY, handedOver);
        log.info("Run {} handed the chat of message {} to the team", run.getId(), received.wamid());
        return END;
    }
}

package com.hatch.engine.run;

import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.engine.tenancy.WorkspaceScope;
import com.hatch.events.MessageReceived;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class MessageReceivedListener {

    private final IncomingMessages incomingMessages;

    MessageReceivedListener(IncomingMessages incomingMessages) {
        this.incomingMessages = incomingMessages;
    }

    @RabbitListener(queues = MessagingConfig.MESSAGE_RECEIVED_QUEUE)
    void onMessageReceived(MessageReceived event) {
        WorkspaceScope.run(event.workspaceId(), () -> incomingMessages.handle(event));
    }
}

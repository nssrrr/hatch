package com.hatch.inbox.conversation;

import com.hatch.events.MessageReceived;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.tenancy.WorkspaceScope;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class MessageReceivedListener {

    private final IncomingMessageService incomingMessages;

    MessageReceivedListener(IncomingMessageService incomingMessages) {
        this.incomingMessages = incomingMessages;
    }

    @RabbitListener(queues = MessagingConfig.MESSAGE_RECEIVED_QUEUE)
    void onMessageReceived(MessageReceived event) {
        WorkspaceScope.run(event.workspaceId(), () -> incomingMessages.store(event));
    }
}

package com.hatch.connector.sending;

import com.hatch.connector.messaging.MessagingConfig;
import com.hatch.connector.tenancy.WorkspaceScope;
import com.hatch.events.MessageSend;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class MessageSendListener {

    private final OutgoingMessageService outgoingMessages;

    MessageSendListener(OutgoingMessageService outgoingMessages) {
        this.outgoingMessages = outgoingMessages;
    }

    @RabbitListener(queues = MessagingConfig.MESSAGE_SEND_QUEUE)
    void onMessageSend(MessageSend request) {
        WorkspaceScope.run(request.workspaceId(), () -> outgoingMessages.send(request));
    }
}

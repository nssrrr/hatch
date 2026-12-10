package com.hatch.inbox.conversation;

import com.hatch.events.MessageSend;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.tenancy.WorkspaceScope;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class MessageSendListener {

    private final BotMessages botMessages;

    MessageSendListener(BotMessages botMessages) {
        this.botMessages = botMessages;
    }

    @RabbitListener(queues = MessagingConfig.MESSAGE_SEND_QUEUE)
    void onMessageSend(MessageSend event) {
        WorkspaceScope.run(event.workspaceId(), () -> botMessages.store(event));
    }
}

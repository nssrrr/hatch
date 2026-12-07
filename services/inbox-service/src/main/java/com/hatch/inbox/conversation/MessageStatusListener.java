package com.hatch.inbox.conversation;

import com.hatch.events.MessageStatus;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.tenancy.WorkspaceScope;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class MessageStatusListener {

    private final ReplyService replies;

    MessageStatusListener(ReplyService replies) {
        this.replies = replies;
    }

    @RabbitListener(queues = MessagingConfig.MESSAGE_STATUS_QUEUE)
    void onMessageStatus(MessageStatus event) {
        WorkspaceScope.run(event.workspaceId(), () -> replies.statusChanged(event));
    }
}

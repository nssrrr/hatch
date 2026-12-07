package com.hatch.inbox.conversation;

import com.hatch.events.MessageSent;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.tenancy.WorkspaceScope;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class MessageSentListener {

    private final ReplyService replies;

    MessageSentListener(ReplyService replies) {
        this.replies = replies;
    }

    @RabbitListener(queues = MessagingConfig.MESSAGE_SENT_QUEUE)
    void onMessageSent(MessageSent event) {
        WorkspaceScope.run(event.workspaceId(), () -> replies.markSent(event));
    }
}

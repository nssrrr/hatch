package com.hatch.inbox.conversation;

import com.hatch.events.ConversationHandedOver;
import com.hatch.inbox.messaging.MessagingConfig;
import com.hatch.inbox.tenancy.WorkspaceScope;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class ConversationHandedOverListener {

    private final TeamChats teamChats;

    ConversationHandedOverListener(TeamChats teamChats) {
        this.teamChats = teamChats;
    }

    @RabbitListener(queues = MessagingConfig.CONVERSATION_HANDED_OVER_QUEUE)
    void onHandedOver(ConversationHandedOver event) {
        WorkspaceScope.run(event.workspaceId(), () -> teamChats.handedOver(event));
    }
}

package com.hatch.engine.pause;

import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.engine.tenancy.WorkspaceScope;
import com.hatch.events.ConversationHandedBack;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class ConversationHandedBackListener {

    private final TeamChats teamChats;

    ConversationHandedBackListener(TeamChats teamChats) {
        this.teamChats = teamChats;
    }

    @RabbitListener(queues = MessagingConfig.CONVERSATION_HANDED_BACK_QUEUE)
    void onHandedBack(ConversationHandedBack event) {
        WorkspaceScope.run(event.workspaceId(), () -> teamChats.handedBack(event));
    }
}

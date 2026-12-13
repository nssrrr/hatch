package com.hatch.engine.pause;

import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.engine.tenancy.WorkspaceScope;
import com.hatch.events.ConversationTakenOver;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class ConversationTakenOverListener {

    private final TeamChats teamChats;

    ConversationTakenOverListener(TeamChats teamChats) {
        this.teamChats = teamChats;
    }

    @RabbitListener(queues = MessagingConfig.CONVERSATION_TAKEN_OVER_QUEUE)
    void onTakenOver(ConversationTakenOver event) {
        WorkspaceScope.run(event.workspaceId(), () -> teamChats.takenOver(event));
    }
}

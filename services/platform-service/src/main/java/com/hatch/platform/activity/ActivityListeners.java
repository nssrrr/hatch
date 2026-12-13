package com.hatch.platform.activity;

import com.hatch.events.AccountConnected;
import com.hatch.events.FlowRunCompleted;
import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.platform.messaging.MessagingConfig;
import com.hatch.platform.tenancy.WorkspaceScope;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class ActivityListeners {

    private final ActivityEvents events;

    ActivityListeners(ActivityEvents events) {
        this.events = events;
    }

    @RabbitListener(queues = MessagingConfig.ACCOUNT_CONNECTED_QUEUE)
    void onAccountConnected(AccountConnected event) {
        WorkspaceScope.run(event.workspaceId(), () -> events.numberConnected(event));
    }

    @RabbitListener(queues = MessagingConfig.MESSAGE_RECEIVED_QUEUE)
    void onMessageReceived(MessageReceived event) {
        WorkspaceScope.run(event.workspaceId(), () -> events.messageReceived(event));
    }

    @RabbitListener(queues = MessagingConfig.FLOW_RUN_COMPLETED_QUEUE)
    void onFlowRunCompleted(FlowRunCompleted event) {
        WorkspaceScope.run(event.workspaceId(), () -> events.runCompleted(event));
    }

    @RabbitListener(queues = MessagingConfig.MESSAGE_SEND_QUEUE)
    void onMessageSend(MessageSend event) {
        WorkspaceScope.run(event.workspaceId(), () -> events.messageSent(event));
    }
}

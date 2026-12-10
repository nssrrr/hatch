package com.hatch.engine.flow;

import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.engine.tenancy.WorkspaceScope;
import com.hatch.events.FlowUnpublished;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class FlowUnpublishedListener {

    private final FlowVersionService versions;

    FlowUnpublishedListener(FlowVersionService versions) {
        this.versions = versions;
    }

    @RabbitListener(queues = MessagingConfig.FLOW_UNPUBLISHED_QUEUE)
    void onFlowUnpublished(FlowUnpublished event) {
        WorkspaceScope.run(event.workspaceId(), () -> versions.turnOff(event));
    }
}

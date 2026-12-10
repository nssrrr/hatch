package com.hatch.engine.flow;

import com.hatch.engine.messaging.MessagingConfig;
import com.hatch.engine.tenancy.WorkspaceScope;
import com.hatch.events.FlowPublished;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

// Events carry no X-Workspace-Id, so the workspace comes from the event itself. The transaction opens inside the scope.
@Component
class FlowPublishedListener {

    private final FlowVersionService versions;

    FlowPublishedListener(FlowVersionService versions) {
        this.versions = versions;
    }

    @RabbitListener(queues = MessagingConfig.FLOW_PUBLISHED_QUEUE)
    void onFlowPublished(FlowPublished event) {
        WorkspaceScope.run(event.workspaceId(), () -> versions.store(event));
    }
}

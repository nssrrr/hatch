package com.hatch.platform.activity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// How many chats one bot has finished, for its milestones
@Entity
@Table(name = "flow_run_counts")
class FlowRunCount {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private UUID flowId;
    private int runsCompleted;

    protected FlowRunCount() {
    }

    FlowRunCount(UUID flowId) {
        this.id = UUID.randomUUID();
        this.flowId = flowId;
    }

    // Returns the bot's new total
    int runCompleted() {
        runsCompleted++;
        return runsCompleted;
    }
}

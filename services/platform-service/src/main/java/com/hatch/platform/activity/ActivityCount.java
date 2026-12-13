package com.hatch.platform.activity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// A workspace's counts for one UTC day, behind the feed's milestones and the dashboard's numbers
@Entity
@Table(name = "activity_counts")
class ActivityCount {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private LocalDate day;
    private int messagesReceived;
    private int runsCompleted;

    // Messages and finished chats arrive on separate listener threads; a save that lost the race fails and is retried
    @Version
    private int version;

    protected ActivityCount() {
    }

    ActivityCount(LocalDate day) {
        this.id = UUID.randomUUID();
        this.day = day;
    }

    void messageReceived() {
        messagesReceived++;
    }

    void runCompleted() {
        runsCompleted++;
    }
}

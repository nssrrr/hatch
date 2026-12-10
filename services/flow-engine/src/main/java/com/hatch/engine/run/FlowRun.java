package com.hatch.engine.run;

import com.hatch.engine.flow.LiveFlow;
import com.hatch.events.MessageReceived;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// One time a customer's message started a flow: which version ran, for whom, and how it ended.
@Entity
@Table(name = "flow_runs")
class FlowRun {

    enum Status { RUNNING, COMPLETED, FAILED }

    private static final int MAX_REASON_LENGTH = 500;

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private UUID flowId;
    private int version;
    private String phoneNumberId;
    private String contactWaId;
    private String startedByWamid;

    @Enumerated(EnumType.STRING)
    private Status status;

    private String failureReason;
    private Instant startedAt;
    private Instant endedAt;

    protected FlowRun() {
    }

    private FlowRun(LiveFlow flow, MessageReceived message) {
        this.id = UUID.randomUUID();
        this.flowId = flow.flowId();
        this.version = flow.version();
        this.phoneNumberId = message.phoneNumberId();
        this.contactWaId = message.contactWaId();
        this.startedByWamid = message.wamid();
        this.status = Status.RUNNING;
        this.startedAt = Instant.now();
    }

    static FlowRun start(LiveFlow flow, MessageReceived message) {
        return new FlowRun(flow, message);
    }

    void completed() {
        this.status = Status.COMPLETED;
        this.endedAt = Instant.now();
    }

    void failed(String reason) {
        this.status = Status.FAILED;
        this.failureReason = reason.length() > MAX_REASON_LENGTH ? reason.substring(0, MAX_REASON_LENGTH) : reason;
        this.endedAt = Instant.now();
    }

    UUID getId() {
        return id;
    }

    Status getStatus() {
        return status;
    }
}

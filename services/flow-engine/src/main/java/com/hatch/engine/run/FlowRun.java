package com.hatch.engine.run;

import com.hatch.engine.flow.LiveFlow;
import com.hatch.events.MessageReceived;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.TenantId;
import org.hibernate.type.SqlTypes;

// One time a customer's message started a flow: which version ran, for whom, the answers it kept, and how it ended.
// A run that asked a question is WAITING until the customer's next text message, which may come in a later transaction.
@Entity
@Table(name = "flow_runs")
class FlowRun {

    enum Status { RUNNING, WAITING, COMPLETED, FAILED, CANCELLED, EXPIRED }

    private static final int MAX_REASON_LENGTH = 500;

    // A longer value is cut. With platform-service allowing 50 names per bot, a run's variables stay small.
    static final int MAX_VALUE_LENGTH = 1000;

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

    // Replaced, never changed in place, so Hibernate always sees a change
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, String> variables = new HashMap<>();

    private String waitingNodeId;
    private Instant waitingSince;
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

    // The question at nodeId has been sent: the run carries on when the customer answers
    void waitFor(String nodeId) {
        this.status = Status.WAITING;
        this.waitingNodeId = nodeId;
        this.waitingSince = Instant.now();
    }

    // The customer's answer to the question the run waited on, kept under that question's name
    void answered(String variable, String answer) {
        this.status = Status.RUNNING;
        this.waitingNodeId = null;
        this.waitingSince = null;
        keep(variable, answer);
    }

    void keep(String variable, String value) {
        Map<String, String> kept = new HashMap<>(variables);
        kept.put(variable, value.length() > MAX_VALUE_LENGTH ? value.substring(0, MAX_VALUE_LENGTH) : value);
        this.variables = kept;
    }

    void completed() {
        end(Status.COMPLETED);
    }

    void failed(String reason) {
        this.failureReason = reason.length() > MAX_REASON_LENGTH ? reason.substring(0, MAX_REASON_LENGTH) : reason;
        end(Status.FAILED);
    }

    // The bot was turned off while the run waited
    void cancelled() {
        end(Status.CANCELLED);
    }

    // The customer took too long to answer
    void expired() {
        end(Status.EXPIRED);
    }

    boolean isWaiting() {
        return status == Status.WAITING;
    }

    boolean hasWaitedLongerThan(Duration limit) {
        return waitingSince != null && waitingSince.plus(limit).isBefore(Instant.now());
    }

    private void end(Status ending) {
        this.status = ending;
        this.waitingNodeId = null;
        this.waitingSince = null;
        this.endedAt = Instant.now();
    }

    UUID getId() {
        return id;
    }

    UUID getFlowId() {
        return flowId;
    }

    int getVersion() {
        return version;
    }

    Status getStatus() {
        return status;
    }

    String getWaitingNodeId() {
        return waitingNodeId;
    }

    Map<String, String> getVariables() {
        return Collections.unmodifiableMap(variables);
    }
}

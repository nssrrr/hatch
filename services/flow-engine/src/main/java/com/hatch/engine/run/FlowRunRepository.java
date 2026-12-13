package com.hatch.engine.run;

import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

// Scoped to the current workspace by @TenantId on FlowRun, except the method named "...AcrossWorkspaces". Waiting runs are read locked (SELECT … FOR UPDATE): an answer
// and a turn off can reach the same run at once, and the second one then sees what the first left.
interface FlowRunRepository extends JpaRepository<FlowRun, UUID> {

    // At most one: the one-active-run index allows a single RUNNING or WAITING run per contact and number
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<FlowRun> findByPhoneNumberIdAndContactWaIdAndStatus(String phoneNumberId, String contactWaId, FlowRun.Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<FlowRun> findAllByFlowIdAndVersionLessThanEqualAndStatus(UUID flowId, int version, FlowRun.Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<FlowRun> findWithLockById(UUID id);

    @Query("SELECT r.id FROM FlowRun r WHERE r.status = com.hatch.engine.run.FlowRun.Status.WAITING AND r.wakeAt <= :now")
    List<UUID> findIdsOfDueRuns(Instant now);

    // Native SQL on purpose: Hibernate's @TenantId filter doesn't apply to it. Only for DueRuns, which then wakes each
    // workspace's runs inside its own scope.
    @Query(value = "SELECT DISTINCT workspace_id FROM flow_runs WHERE status = 'WAITING' AND wake_at <= :now", nativeQuery = true)
    List<UUID> findWorkspaceIdsWithDueRunsAcrossWorkspaces(Instant now);
}

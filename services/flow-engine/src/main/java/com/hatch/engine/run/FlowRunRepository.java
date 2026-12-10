package com.hatch.engine.run;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

// Scoped to the current workspace by @TenantId on FlowRun. Waiting runs are read locked (SELECT … FOR UPDATE): an answer
// and a turn off can reach the same run at once, and the second one then sees what the first left.
interface FlowRunRepository extends JpaRepository<FlowRun, UUID> {

    // At most one: the one-active-run index allows a single RUNNING or WAITING run per contact and number
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<FlowRun> findByPhoneNumberIdAndContactWaIdAndStatus(String phoneNumberId, String contactWaId, FlowRun.Status status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<FlowRun> findAllByFlowIdAndVersionLessThanEqualAndStatus(UUID flowId, int version, FlowRun.Status status);
}

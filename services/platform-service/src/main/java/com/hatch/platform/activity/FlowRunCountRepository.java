package com.hatch.platform.activity;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Scoped to the current workspace by @TenantId on FlowRunCount
interface FlowRunCountRepository extends JpaRepository<FlowRunCount, UUID> {

    Optional<FlowRunCount> findByFlowId(UUID flowId);
}

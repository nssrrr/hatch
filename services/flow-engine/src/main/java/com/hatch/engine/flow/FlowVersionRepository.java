package com.hatch.engine.flow;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Scoped to the current workspace by @TenantId on FlowVersion
interface FlowVersionRepository extends JpaRepository<FlowVersion, UUID> {

    boolean existsByFlowIdAndVersion(UUID flowId, int version);

    Optional<FlowVersion> findByFlowIdAndVersion(UUID flowId, int version);

    List<FlowVersion> findAllByFlowId(UUID flowId);

    List<FlowVersion> findAllByFlowIdAndVersionLessThanEqual(UUID flowId, int version);

    List<FlowVersion> findAllByLiveTrueOrderByPublishedAtAsc();
}

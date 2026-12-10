package com.hatch.platform.flow;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

// Scoped to the current workspace by @TenantId on FlowVersion and Flow
interface FlowVersionRepository extends JpaRepository<FlowVersion, UUID> {

    Optional<FlowVersion> findTopByFlowIdOrderByVersionDesc(UUID flowId);

    @Query("select new com.hatch.platform.flow.LiveFlow(f.id, f.name, v.definition) from Flow f join FlowVersion v on v.flowId = f.id and v.version = f.liveVersion where f.id <> :flowId")
    List<LiveFlow> findLiveFlowsOtherThan(UUID flowId);
}

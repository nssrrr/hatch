package com.hatch.engine.run;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Scoped to the current workspace by @TenantId on FlowRun
interface FlowRunRepository extends JpaRepository<FlowRun, UUID> {
}

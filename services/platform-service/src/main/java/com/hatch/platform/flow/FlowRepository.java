package com.hatch.platform.flow;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Scoped to the current workspace by @TenantId on Flow
interface FlowRepository extends JpaRepository<Flow, UUID> {

    List<Flow> findAllByOrderByUpdatedAtDesc();
}

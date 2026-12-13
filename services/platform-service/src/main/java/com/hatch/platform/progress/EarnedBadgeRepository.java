package com.hatch.platform.progress;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Scoped to the current workspace by @TenantId on EarnedBadge
interface EarnedBadgeRepository extends JpaRepository<EarnedBadge, UUID> {

    boolean existsByBadge(Badge badge);
}

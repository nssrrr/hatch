package com.hatch.platform.tenancy;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TenantProbeRepository extends JpaRepository<TenantProbe, UUID> {
}

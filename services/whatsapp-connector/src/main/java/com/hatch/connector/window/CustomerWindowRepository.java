package com.hatch.connector.window;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Workspace-scoped by @TenantId: only sees the current workspace's windows
interface CustomerWindowRepository extends JpaRepository<CustomerWindow, UUID> {

    Optional<CustomerWindow> findByPhoneNumberIdAndWaId(String phoneNumberId, String waId);
}

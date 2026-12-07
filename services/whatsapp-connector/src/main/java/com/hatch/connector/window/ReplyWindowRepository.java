package com.hatch.connector.window;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Workspace-scoped by @TenantId: only sees the current workspace's windows
interface ReplyWindowRepository extends JpaRepository<ReplyWindow, UUID> {

    Optional<ReplyWindow> findByPhoneNumberIdAndWaId(String phoneNumberId, String waId);
}

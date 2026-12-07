package com.hatch.connector.sending;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

// Workspace-scoped by @TenantId
interface SentMessageRepository extends JpaRepository<SentMessage, UUID> {

    @Query("SELECT s.messageId FROM SentMessage s WHERE s.wamid = :wamid")
    Optional<UUID> findMessageIdByWamid(String wamid);
}

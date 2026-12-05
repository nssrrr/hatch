package com.hatch.inbox.conversation;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Workspace-scoped by @TenantId, like every repository here
interface MessageRepository extends JpaRepository<Message, UUID> {

    boolean existsByWamid(String wamid);
}

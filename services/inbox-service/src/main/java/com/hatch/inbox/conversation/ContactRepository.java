package com.hatch.inbox.conversation;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Workspace-scoped by @TenantId, like every repository here
interface ContactRepository extends JpaRepository<Contact, UUID> {

    Optional<Contact> findByWaId(String waId);
}

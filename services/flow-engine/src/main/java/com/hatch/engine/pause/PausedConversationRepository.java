package com.hatch.engine.pause;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Scoped to the current workspace by @TenantId on PausedConversation
interface PausedConversationRepository extends JpaRepository<PausedConversation, UUID> {

    Optional<PausedConversation> findByPhoneNumberIdAndContactWaId(String phoneNumberId, String contactWaId);
}

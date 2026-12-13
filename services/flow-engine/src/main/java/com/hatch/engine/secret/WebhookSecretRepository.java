package com.hatch.engine.secret;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

// Scoped to the current workspace by @TenantId on WebhookSecret, which has at most one row per workspace
interface WebhookSecretRepository extends JpaRepository<WebhookSecret, UUID> {

    Optional<WebhookSecret> findFirstBy();
}

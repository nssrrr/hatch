package com.hatch.connector.account;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

// Workspace-scoped by @TenantId: every method here only sees the current workspace's numbers, except the ones named
// "...AcrossWorkspaces".
interface WhatsAppAccountRepository extends JpaRepository<WhatsAppAccount, UUID> {

    Optional<WhatsAppAccount> findByPhoneNumberId(String phoneNumberId);

    default WhatsAppAccount getByPhoneNumberId(String phoneNumberId) {
        return findByPhoneNumberId(phoneNumberId).orElseThrow(() -> new IllegalStateException("Phone number ID " + phoneNumberId + " isn't connected in this workspace"));
    }

    Optional<WhatsAppAccount> findFirstByWabaIdOrderByConnectedAtDesc(String wabaId);

    List<WhatsAppAccount> findAllByOrderByConnectedAtAsc();

    // Native SQL on purpose: Hibernate's @TenantId filter doesn't apply to it. Only for NumberOwners.
    @Query(value = "SELECT workspace_id FROM whatsapp_accounts WHERE phone_number_id = :phoneNumberId", nativeQuery = true)
    Optional<UUID> findWorkspaceIdAcrossWorkspaces(String phoneNumberId);

    // Native SQL for the same reason, and only for NumberOwners. Numbers of one business account can be in several workspaces.
    @Query(value = "SELECT DISTINCT workspace_id FROM whatsapp_accounts WHERE waba_id = :wabaId", nativeQuery = true)
    List<UUID> findWorkspaceIdsByWabaIdAcrossWorkspaces(String wabaId);
}

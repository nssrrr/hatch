package com.hatch.connector.account;

import com.hatch.connector.meta.MetaPhoneNumber;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.TenantId;

// A WhatsApp Business number connected to a workspace. The access token is only ever held encrypted (TokenCipher).
@Entity
@Table(name = "whatsapp_accounts")
public class WhatsAppAccount {

    @Id
    private UUID id;

    @TenantId
    private UUID workspaceId;

    private String phoneNumberId;
    private String wabaId;
    private String displayNumber;
    private String verifiedName;
    private String accessTokenEncrypted;
    private Instant connectedAt;

    protected WhatsAppAccount() {
    }

    private WhatsAppAccount(String phoneNumberId) {
        this.id = UUID.randomUUID();
        this.phoneNumberId = phoneNumberId;
    }

    static WhatsAppAccount forNumber(String phoneNumberId) {
        return new WhatsAppAccount(phoneNumberId);
    }

    // Connecting again (say, with a new token) refreshes everything Meta told us
    void connect(String wabaId, MetaPhoneNumber number, String accessTokenEncrypted) {
        this.wabaId = wabaId;
        this.displayNumber = number.displayPhoneNumber();
        this.verifiedName = number.verifiedName();
        this.accessTokenEncrypted = accessTokenEncrypted;
        this.connectedAt = Instant.now();
    }

    UUID getId() {
        return id;
    }

    UUID getWorkspaceId() {
        return workspaceId;
    }

    String getPhoneNumberId() {
        return phoneNumberId;
    }

    String getWabaId() {
        return wabaId;
    }

    String getDisplayNumber() {
        return displayNumber;
    }

    String getVerifiedName() {
        return verifiedName;
    }

    Instant getConnectedAt() {
        return connectedAt;
    }

    String getAccessTokenEncrypted() {
        return accessTokenEncrypted;
    }
}

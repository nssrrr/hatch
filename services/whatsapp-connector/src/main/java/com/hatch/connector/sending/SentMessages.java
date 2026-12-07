package com.hatch.connector.sending;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

// Which of the current workspace's messages Meta knows by a wamid, for its status webhooks. Goes through the @TenantId
// filter, so a status can only ever reach a message of the workspace that owns the number.
@Component
public class SentMessages {

    private final SentMessageRepository sentMessages;

    SentMessages(SentMessageRepository sentMessages) {
        this.sentMessages = sentMessages;
    }

    public Optional<UUID> messageIdOf(String wamid) {
        return sentMessages.findMessageIdByWamid(wamid);
    }
}

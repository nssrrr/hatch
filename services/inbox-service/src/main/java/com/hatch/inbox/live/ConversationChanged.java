package com.hatch.inbox.live;

import java.util.UUID;

// Something in a conversation changed: a message arrived, a reply was sent, or a reply's status moved. Published inside
// the transaction that made the change; InboxSockets tells the workspace's browsers once that transaction has committed.
public record ConversationChanged(UUID workspaceId, UUID conversationId) {
}

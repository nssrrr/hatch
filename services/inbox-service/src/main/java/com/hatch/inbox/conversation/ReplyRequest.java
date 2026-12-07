package com.hatch.inbox.conversation;

import java.util.UUID;

// What the composer sends. The browser picks id, so a double-click or a retried request is the same reply.
record ReplyRequest(UUID id, String text) {
}

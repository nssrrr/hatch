package com.hatch.inbox.conversation;

import java.util.List;
import java.util.UUID;

// What the template picker sends. The browser picks id, as for a reply. headerValues and bodyValues fill the template's
// variables in order. text is the filled-in body the browser previewed: the chat shows it, while the connector builds what
// WhatsApp sends from the template itself.
record TemplateSendRequest(UUID id, String name, String language, List<String> headerValues, List<String> bodyValues, String text) {
}

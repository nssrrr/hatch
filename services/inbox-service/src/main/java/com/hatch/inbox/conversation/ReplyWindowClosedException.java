package com.hatch.inbox.conversation;

import java.util.UUID;

// WhatsApp only allows free-form replies within 24 hours of the customer's last message
public class ReplyWindowClosedException extends RuntimeException {

    // What the agent reads. The connector and the composer's closed card say the same.
    public static final String FOR_THE_AGENT = "It's been more than 24 hours since this customer last wrote, so WhatsApp only allows templates. You can reply freely once they write again.";

    ReplyWindowClosedException(UUID conversationId) {
        super("The 24-hour reply window of conversation " + conversationId + " has closed");
    }
}

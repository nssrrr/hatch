package com.hatch.simulator.graph;

import com.hatch.simulator.phone.ChatMessage;
import java.util.List;

// Meta's answer to POST /{phone-number-id}/messages: who it went to (as given, and as a WhatsApp ID) and the new wamid
record AcceptedMessages(String messagingProduct, List<Contact> contacts, List<Message> messages) {

    static AcceptedMessages of(String to, ChatMessage message) {
        return new AcceptedMessages("whatsapp", List.of(new Contact(to, message.customerWaId())), List.of(new Message(message.wamid())));
    }

    record Contact(String input, String waId) {
    }

    record Message(String id) {
    }
}

package com.hatch.engine.run;

import com.hatch.engine.flow.PublishedFlow;
import com.hatch.events.MessageReceived;
import com.hatch.events.flow.WebhookNode;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// The JSON a Webhook step POSTs to the business's system. The same shape on every call: the business builds against it,
// so a change here is a change to Hatch's API.
record WebhookRequest(Bot bot, UUID run, String step, Contact contact, Map<String, String> variables, Instant sentAt) {

    record Bot(UUID id, String name, int version) {
    }

    // phone is international, with the "+"; name is what WhatsApp gave, and may be null
    record Contact(String name, String phone) {
    }

    static WebhookRequest of(PublishedFlow flow, FlowRun run, WebhookNode node, MessageReceived message) {
        Bot bot = new Bot(flow.flowId(), flow.name(), flow.version());
        Contact contact = new Contact(message.contactName(), "+" + message.contactWaId());
        return new WebhookRequest(bot, run.getId(), node.id(), contact, run.getVariables(), Instant.now());
    }
}

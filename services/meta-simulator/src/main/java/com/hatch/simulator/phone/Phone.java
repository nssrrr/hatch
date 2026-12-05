package com.hatch.simulator.phone;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.business.Businesses;
import com.hatch.simulator.webhook.Delivery;
import com.hatch.simulator.webhook.WebhookSender;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;

// The pretend phone: customers write to a business number, and Meta (the simulator) passes it on to Hatch.
// Messages live in memory, oldest first, so a restart clears the phone (slice 2 keeps them in a file).
@Component
public class Phone {

    private final Businesses businesses;
    private final WebhookSender webhooks;
    private final List<ChatMessage> messages = new CopyOnWriteArrayList<>();

    Phone(Businesses businesses, WebhookSender webhooks) {
        this.businesses = businesses;
        this.webhooks = webhooks;
    }

    // The message only lands on the phone once it's been handed to the webhook sender, so a misconfigured simulator
    // (no app secret) shows an error instead of a message that looks sent
    public Delivery send(CustomerMessage request) {
        Business business = businesses.getByPhoneNumberId(request.phoneNumberId());
        ChatMessage message = ChatMessage.from(request);
        Delivery delivery = webhooks.deliver(business, message.wamid(), message.toWebhookPayload(business));
        messages.add(message);
        return delivery;
    }

    public List<ChatMessage> messages() {
        return List.copyOf(messages);
    }
}

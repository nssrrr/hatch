package com.hatch.simulator.phone;

import com.hatch.simulator.business.Business;
import com.hatch.simulator.business.Businesses;
import com.hatch.simulator.phone.ChatMessage.Sender;
import com.hatch.simulator.phone.ChatMessage.Status;
import com.hatch.simulator.webhook.Delivery;
import com.hatch.simulator.webhook.WebhookSender;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

// The pretend phone: customers write to a business number, and Meta (the simulator) passes it on to Hatch. The
// business's replies, sent through the Graph API, land here too, and their statuses go back to Hatch as webhooks.
// Messages live in memory, oldest first, so a restart clears the phone (slice 2 keeps them in a file).
@Component
public class Phone {

    private static final Logger log = LoggerFactory.getLogger(Phone.class);

    // Meta answers a send straight away and reports the message's progress a moment later, one step at a time
    private static final long STATUS_DELAY_MILLIS = 1000;
    private static final Duration CUSTOMER_SERVICE_WINDOW = Duration.ofHours(24);

    private final Businesses businesses;
    private final WebhookSender webhooks;
    private final List<ChatMessage> messages = new CopyOnWriteArrayList<>();
    private final Executor afterAMoment = CompletableFuture.delayedExecutor(STATUS_DELAY_MILLIS, TimeUnit.MILLISECONDS);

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

    // The business writes to a customer through the Graph API. Like Meta, "to" may have a "+" or spaces; the phone
    // keeps the WhatsApp ID, digits only, and the customer's name from their own messages.
    public ChatMessage receiveText(Business business, String to, String text) {
        String customerWaId = waIdOf(to);
        return receive(business, ChatMessage.businessText(business, customerWaId, nameOf(customerWaId), text));
    }

    public ChatMessage receiveTemplate(Business business, String to, String text, List<String> quickReplies) {
        String customerWaId = waIdOf(to);
        return receive(business, ChatMessage.businessTemplate(business, customerWaId, nameOf(customerWaId), text, quickReplies));
    }

    public ChatMessage receiveInteractive(Business business, String to, String text, List<MessageChoice> choices, String listButton) {
        String customerWaId = waIdOf(to);
        return receive(business, ChatMessage.businessInteractive(business, customerWaId, nameOf(customerWaId), text, choices, listButton));
    }

    private ChatMessage receive(Business business, ChatMessage message) {
        messages.add(message);
        later(() -> deliver(business, message));
        return message;
    }

    private static String waIdOf(String to) {
        return to.replaceAll("\\D", "");
    }

    // Like typing a message, but the webhook is Meta's "button" message answering a template, or its "interactive"
    // button_reply or list_reply answering reply buttons or a list
    public Delivery tap(Tap tap) {
        ChatMessage tapped = tappedMessage(tap);
        Business business = businesses.getByPhoneNumberId(tapped.phoneNumberId());
        ChatMessage message = ChatMessage.tapOf(tapped, tap.customerName(), tap.text()).orElseThrow(() -> new IllegalArgumentException("That message has no “" + tap.text() + "” button"));
        Delivery delivery = webhooks.deliver(business, message.wamid(), message.toWebhookPayload(business));
        messages.add(message);
        return delivery;
    }

    private ChatMessage tappedMessage(Tap tap) {
        for (ChatMessage message : messages) {
            if (message.wamid().equals(tap.wamid())) return message;
        }
        throw new IllegalArgumentException("No message " + tap.wamid() + " on the phone");
    }

    // The customer has the chat open: the business's messages that reached the phone are read
    public void read(String phoneNumberId, String customerWaId) {
        Business business = businesses.getByPhoneNumberId(phoneNumberId);
        for (ChatMessage message : messages) {
            if (message.sender() != Sender.BUSINESS || !message.isIn(phoneNumberId, customerWaId)) continue;
            move(business, message.wamid(), Status.DELIVERED, Status.READ);
        }
    }

    public List<ChatMessage> messages() {
        return List.copyOf(messages);
    }

    // Like Meta, a free-form message to a customer who hasn't written in 24 hours is accepted first, then fails. A template
    // needs no open window: that's what templates are for.
    private void deliver(Business business, ChatMessage message) {
        if (!message.template() && !customerWroteWithinWindow(message)) {
            move(business, message.wamid(), Status.ACCEPTED, Status.FAILED);
            return;
        }
        move(business, message.wamid(), Status.ACCEPTED, Status.SENT);
        later(() -> move(business, message.wamid(), Status.SENT, Status.DELIVERED));
    }

    private boolean customerWroteWithinWindow(ChatMessage businessMessage) {
        for (ChatMessage message : messages.reversed()) {
            if (message.sender() != Sender.CUSTOMER || !message.isIn(businessMessage.phoneNumberId(), businessMessage.customerWaId())) continue;
            return message.sentAt().plus(CUSTOMER_SERVICE_WINDOW).isAfter(businessMessage.sentAt());
        }
        return false;
    }

    // Tells Hatch only when the message really moved, so each status goes out once and never backwards
    private void move(Business business, String wamid, Status from, Status to) {
        Optional<ChatMessage> moved = changeStatus(wamid, from, to);
        if (moved.isEmpty()) return;
        webhooks.deliver(business, wamid, moved.get().toStatusWebhookPayload(business));
    }

    private synchronized Optional<ChatMessage> changeStatus(String wamid, Status from, Status to) {
        for (int index = 0; index < messages.size(); index++) {
            ChatMessage message = messages.get(index);
            if (!message.wamid().equals(wamid) || message.status() != from) continue;
            ChatMessage moved = message.withStatus(to);
            messages.set(index, moved);
            return Optional.of(moved);
        }
        return Optional.empty();
    }

    // Nothing waits for a status update, so one that fails is logged here rather than lost in the thread pool
    private void later(Runnable step) {
        afterAMoment.execute(() -> runLogged(step));
    }

    private static void runLogged(Runnable step) {
        try {
            step.run();
        } catch (RuntimeException failed) {
            log.error("A status update for Hatch failed", failed);
        }
    }

    private String nameOf(String customerWaId) {
        for (ChatMessage message : messages.reversed()) {
            if (message.sender() == Sender.CUSTOMER && message.customerWaId().equals(customerWaId)) return message.customerName();
        }
        return null;
    }
}

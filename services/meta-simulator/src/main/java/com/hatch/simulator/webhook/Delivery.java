package com.hatch.simulator.webhook;

import com.hatch.simulator.business.Business;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

// One attempt to deliver a webhook, for the page's delivery log. subject is what it was about: a message's wamid, or a
// template's ID. httpStatus is what Hatch answered, or null when nothing was answered: the business account isn't
// subscribed, or Hatch couldn't be reached.
public record Delivery(Instant at, String businessName, String subject, Integer httpStatus, String result, String payload) {

    private static final int MAX_ANSWER_SHOWN = 300;

    static Delivery notSubscribed(Business business, String subject, byte[] payload) {
        String result = "Not sent: " + business.name() + "'s WhatsApp Business Account hasn't subscribed an app. Connect the number in Hatch first.";
        return new Delivery(Instant.now(), business.name(), subject, null, result, text(payload));
    }

    static Delivery answered(Business business, String subject, byte[] payload, int httpStatus, String answer) {
        String result = "Hatch answered " + httpStatus + (answer.isBlank() ? "" : ": " + shortened(answer));
        return new Delivery(Instant.now(), business.name(), subject, httpStatus, result, text(payload));
    }

    static Delivery unreachable(Business business, String subject, byte[] payload, String webhookUrl, String error) {
        String result = "Couldn't reach " + webhookUrl + ": " + error;
        return new Delivery(Instant.now(), business.name(), subject, null, result, text(payload));
    }

    private static String text(byte[] payload) {
        return new String(payload, StandardCharsets.UTF_8);
    }

    private static String shortened(String answer) {
        if (answer.length() <= MAX_ANSWER_SHOWN) return answer;
        return answer.substring(0, MAX_ANSWER_SHOWN) + "…";
    }
}

package com.hatch.simulator.phone;

import java.util.regex.Pattern;

// What the pretend phone sends: who the customer is, which business number they write to, and the text.
// Numbers are kept as Meta keeps them: digits only, country code first, no "+".
public record CustomerMessage(String phoneNumberId, String customerName, String customerWaId, String text) {

    private static final Pattern WA_ID = Pattern.compile("\\d{7,15}");
    private static final int MAX_TEXT_LENGTH = 4096;

    public CustomerMessage {
        customerName = customerName == null ? "" : customerName.strip();
        customerWaId = customerWaId == null ? "" : customerWaId.replaceAll("[\\s+()-]", "");
        text = text == null ? "" : text.strip();
        if (phoneNumberId == null || phoneNumberId.isBlank()) throw new IllegalArgumentException("Pick the business number to write to");
        if (customerName.isEmpty()) throw new IllegalArgumentException("Give the customer a name");
        if (!WA_ID.matcher(customerWaId).matches()) throw new IllegalArgumentException("A customer's number is 7 to 15 digits, country code first");
        if (text.isEmpty()) throw new IllegalArgumentException("Type a message first");
        if (text.length() > MAX_TEXT_LENGTH) throw new IllegalArgumentException("Meta allows at most 4096 characters in a text message");
    }
}

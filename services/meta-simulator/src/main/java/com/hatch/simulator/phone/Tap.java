package com.hatch.simulator.phone;

// The customer taps a button under one of the business's messages: a template's quick reply, a reply button or a list
// choice, by its text. wamid is the tapped message's; the customer's name comes from the page, as with a typed message,
// since a restart forgets the phone's chats.
public record Tap(String wamid, String customerName, String text) {

    public Tap {
        customerName = customerName == null ? "" : customerName.strip();
        if (wamid == null || wamid.isBlank()) throw new IllegalArgumentException("Tap a button under one of the business's messages");
        if (customerName.isEmpty()) throw new IllegalArgumentException("Give the customer a name");
        if (text == null || text.isBlank()) throw new IllegalArgumentException("Tap one of the message's buttons");
    }
}

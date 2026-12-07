package com.hatch.simulator.graph;

// POST /{phone-number-id}/messages, as Hatch sends it. Only text messages for now: other types come when Hatch sends them.
record OutgoingMessage(String messagingProduct, String recipientType, String to, String type, Text text) {

    private static final int MAX_TEXT_LENGTH = 4096;

    // Refused the way Meta refuses a request with a missing or wrong parameter
    void check() {
        if (!"whatsapp".equals(messagingProduct)) throw GraphException.invalidParameter("(#100) The parameter messaging_product is required.");
        if (to == null || to.isBlank()) throw GraphException.invalidParameter("(#100) The parameter to is required.");
        if (!"text".equals(type)) throw GraphException.invalidParameter("(#100) The simulator only sends text messages so far, not " + type + ".");
        if (text == null || text.body() == null || text.body().isBlank()) throw GraphException.invalidParameter("(#100) The parameter text['body'] is required.");
        if (text.body().length() > MAX_TEXT_LENGTH) throw GraphException.invalidParameter("(#100) Param text['body'] must be at most 4096 characters long.");
    }

    record Text(String body, Boolean previewUrl) {
    }
}

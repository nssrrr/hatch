package com.hatch.connector.window;

import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Component;

// The 24-hour window of each of the current workspace's customers, per number. Incoming messages open it, and free-form
// messages only go out while it's open. Meta enforces the same rule; checking here too means a reply the inbox let through
// by mistake fails at once with a clear reason, instead of with Meta's error code a moment later.
@Component
public class CustomerWindows {

    private final CustomerWindowRepository windows;

    CustomerWindows(CustomerWindowRepository windows) {
        this.windows = windows;
    }

    // Must run in a transaction inside the number's workspace. Flushed straight away, so that when a customer's first two
    // messages arrive at the same moment, the second fails on the unique key before its event is published. Its webhook
    // answers 500, and Meta's retry finds the row.
    public void customerWrote(String phoneNumberId, String waId, Instant sentAt) {
        Optional<CustomerWindow> window = windows.findByPhoneNumberIdAndWaId(phoneNumberId, waId);
        if (window.isEmpty()) {
            windows.saveAndFlush(CustomerWindow.opened(phoneNumberId, waId, sentAt));
            return;
        }
        window.get().customerWrote(sentAt);
    }

    // A customer who never wrote has no window at all
    public boolean isOpen(String phoneNumberId, String waId, Instant now) {
        Optional<CustomerWindow> window = windows.findByPhoneNumberIdAndWaId(phoneNumberId, waId);
        return window.isPresent() && window.get().isOpenAt(now);
    }
}

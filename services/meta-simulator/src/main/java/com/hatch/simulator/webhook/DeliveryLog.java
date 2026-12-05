package com.hatch.simulator.webhook;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.springframework.stereotype.Component;

// The last webhook deliveries, newest first, for the page. Older ones fall off the end.
@Component
public class DeliveryLog {

    private static final int KEPT = 50;

    private final Deque<Delivery> newestFirst = new ArrayDeque<>();

    synchronized Delivery add(Delivery delivery) {
        newestFirst.addFirst(delivery);
        if (newestFirst.size() > KEPT) newestFirst.removeLast();
        return delivery;
    }

    public synchronized List<Delivery> newestFirst() {
        return List.copyOf(newestFirst);
    }
}

package com.hatch.simulator.hooks;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import org.springframework.stereotype.Component;

// The last calls to the pretend businesses' systems, newest first, in memory. The address is open, so the log is short
// and each call capped (HookController): a stranger can't fill the simulator up.
@Component
public class HookCalls {

    private static final int KEPT = 20;

    private final Deque<HookCall> newestFirst = new ArrayDeque<>();

    synchronized void add(HookCall call) {
        newestFirst.addFirst(call);
        if (newestFirst.size() > KEPT) newestFirst.removeLast();
    }

    public synchronized List<HookCall> newestFirst() {
        return List.copyOf(newestFirst);
    }
}

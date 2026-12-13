package com.hatch.simulator.hooks;

import java.nio.charset.StandardCharsets;

// What a pretend business's system answers Hatch's Webhook calls with, set on the page: an HTTP status, a body (JSON, or
// anything to see what Hatch does with it) and a wait before answering, to play a slow system
public record HookAnswer(int status, String body, int delaySeconds) {

    static final HookAnswer OK = new HookAnswer(200, "{}", 0);
    static final int MAX_DELAY_SECONDS = 30;

    public HookAnswer {
        body = body == null ? "" : body;
    }

    // Checked here rather than in the constructor, so the page gets the reason instead of Jackson's
    public HookAnswer checked() {
        if (status < 200 || status > 599) throw new IllegalArgumentException("A status is from 200 to 599, not " + status);
        if (delaySeconds < 0 || delaySeconds > MAX_DELAY_SECONDS) throw new IllegalArgumentException("A wait is from 0 to " + MAX_DELAY_SECONDS + " seconds, not " + delaySeconds);
        if (body.getBytes(StandardCharsets.UTF_8).length > HookController.MAX_BODY_BYTES) throw new IllegalArgumentException("An answer can be at most " + HookController.MAX_BODY_BYTES + " bytes");
        return this;
    }
}

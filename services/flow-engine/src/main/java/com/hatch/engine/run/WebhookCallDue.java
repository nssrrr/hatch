package com.hatch.engine.run;

import com.hatch.events.flow.WebhookNode.Save;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// A Spring event, not a RabbitMQ one: the call a run's Webhook step wants made, which WebhookCalls makes once the
// step's transaction has committed. The step signs the body itself (signature, from WebhookSecrets), so the secret never
// leaves its transaction. deadline is the run's wake time, which tells this visit to the step from a later one in a loop.
record WebhookCallDue(UUID workspaceId, UUID runId, String nodeId, Instant deadline, String url, String body, String signature, List<Save> saves) {

    // The same for every try of this call, so the business can drop a repeat
    UUID deliveryId() {
        String call = runId + ":" + nodeId + ":" + deadline.toEpochMilli();
        return UUID.nameUUIDFromBytes(call.getBytes(StandardCharsets.UTF_8));
    }
}

package com.hatch.simulator.webhook;

import com.hatch.simulator.SimulatorProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

// What Meta puts in X-Hub-Signature-256: "sha256=" plus the hex HMAC-SHA256 of the exact body bytes, keyed with the app secret
@Component
class WebhookSignature {

    private static final String ALGORITHM = "HmacSHA256";

    private final SimulatorProperties simulator;

    WebhookSignature(SimulatorProperties simulator) {
        this.simulator = simulator;
    }

    String of(byte[] body) {
        if (simulator.appSecret().isBlank()) throw new IllegalStateException("SIMULATOR_APP_SECRET is not set, so the simulator can't sign webhooks");
        return "sha256=" + HexFormat.of().formatHex(hmacOf(body));
    }

    private byte[] hmacOf(byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(simulator.appSecret().getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return mac.doFinal(body);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not compute the HMAC-SHA256 of a webhook", e);
        }
    }
}

package com.hatch.simulator.hooks;

import com.hatch.simulator.business.Business;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

// The Hatch webhook secret pasted for each pretend business, by its hook name, as a real business keeps it on its own
// server. Used only to check the calls' X-Hatch-Signature-256, the way Hatch tells businesses to. In memory, like the
// rest of the simulator, and never sent back to the page: it only says whether one is set.
@Component
public class HookSecrets {

    static final String SIGNATURE_HEADER = "X-Hatch-Signature-256";
    private static final String ALGORITHM = "HmacSHA256";

    private final Map<String, String> byHookName = new ConcurrentHashMap<>();

    // A blank secret forgets the one pasted before
    public void set(Business business, String secret) {
        if (secret == null || secret.isBlank()) {
            byHookName.remove(business.hookName());
            return;
        }
        byHookName.put(business.hookName(), secret.strip());
    }

    public boolean isSet(Business business) {
        return byHookName.containsKey(business.hookName());
    }

    HookSignature check(Business business, String signature, byte[] body) {
        if (signature == null) return HookSignature.UNSIGNED;
        String secret = byHookName.get(business.hookName());
        if (secret == null) return HookSignature.NO_SECRET;
        String expected = "sha256=" + HexFormat.of().formatHex(hmacOf(secret, body));
        // Compared in constant time, as a business should, so the check doesn't leak how much of a guess was right
        boolean matches = MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), signature.getBytes(StandardCharsets.UTF_8));
        return matches ? HookSignature.MATCHES : HookSignature.DOESNT_MATCH;
    }

    private static byte[] hmacOf(String secret, byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return mac.doFinal(body);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not compute the HMAC-SHA256 of a Hatch webhook call", e);
        }
    }
}

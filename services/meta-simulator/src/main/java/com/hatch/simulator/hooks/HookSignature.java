package com.hatch.simulator.hooks;

// What the page says about a call's X-Hatch-Signature-256, checked with the secret pasted for its business
public enum HookSignature {
    // The HMAC of the body with the pasted secret is the one Hatch sent
    MATCHES,
    // Signed, but not with the pasted secret, or the body changed on the way
    DOESNT_MATCH,
    // Signed, but no secret is pasted for this business yet, so there's nothing to check it with
    NO_SECRET,
    // No signature at all
    UNSIGNED
}

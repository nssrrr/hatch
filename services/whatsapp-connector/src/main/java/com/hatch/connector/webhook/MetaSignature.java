package com.hatch.connector.webhook;

import com.hatch.connector.meta.MetaProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

// Meta signs every webhook with our app secret: X-Hub-Signature-256 is "sha256=" plus the hex HMAC-SHA256 of the raw body.
// It has to be the exact bytes Meta sent. Parsing the JSON and writing it out again changes them.
@Component
class MetaSignature {

    private static final String PREFIX = "sha256=";
    private static final String ALGORITHM = "HmacSHA256";

    private final MetaProperties meta;

    MetaSignature(MetaProperties meta) {
        this.meta = meta;
    }

    boolean isValid(byte[] body, String header) {
        if (meta.appSecret().isBlank()) throw new IllegalStateException("META_APP_SECRET is not set, so no Meta webhook can be verified");
        if (header == null || !header.startsWith(PREFIX)) return false;
        byte[] expected = HexFormat.of().formatHex(hmacOf(body)).getBytes(StandardCharsets.US_ASCII);
        byte[] received = header.substring(PREFIX.length()).toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, received);
    }

    private byte[] hmacOf(byte[] body) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(meta.appSecret().getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return mac.doFinal(body);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Could not compute the HMAC-SHA256 of a Meta webhook", e);
        }
    }
}

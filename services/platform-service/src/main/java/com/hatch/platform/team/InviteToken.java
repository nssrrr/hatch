package com.hatch.platform.team;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;

// The secret in an invite link. Only its SHA-256 is stored (decisions.md, 2026-12-13): the database can recognise a token
// it's shown, but a leaked row can't be turned back into a working link.
final class InviteToken {

    private static final int RANDOM_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private InviteToken() {
    }

    // 256 random bits, URL-safe, so it can sit in a link as it is
    static String generate() {
        byte[] bytes = new byte[RANDOM_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    // A missing token hashes like an empty one, which matches no invite
    static String hashOf(String token) {
        byte[] digest = sha256().digest(Objects.requireNonNullElse(token, "").getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(digest);
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("This JVM has no SHA-256, so invite tokens can't be checked", missing);
        }
    }
}

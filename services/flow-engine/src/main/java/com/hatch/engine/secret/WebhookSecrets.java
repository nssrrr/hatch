package com.hatch.engine.secret;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// The current workspace's secret for signing its Webhook calls, made on first use: by the first call, or the first look
// at the Settings card, whichever comes first. The business keeps a copy to check X-Hatch-Signature-256 with, so unlike
// WhatsApp tokens it is shown to the workspace's members (decisions.md, 2026-12-12).
@Service
public class WebhookSecrets {

    private static final String PREFIX = "whsec_";
    private static final int SECRET_BYTES = 32;
    private static final String HMAC = "HmacSHA256";

    private final WebhookSecretRepository repository;
    private final SecretCipher cipher;
    private final TransactionTemplate ownTransaction;
    private final SecureRandom random = new SecureRandom();

    WebhookSecrets(WebhookSecretRepository repository, SecretCipher cipher, PlatformTransactionManager transactions) {
        this.repository = repository;
        this.cipher = cipher;
        this.ownTransaction = new TransactionTemplate(transactions);
        this.ownTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional
    public WebhookSecretDto current() {
        WebhookSecret secret = storedOrNew();
        return new WebhookSecretDto(cipher.decrypt(secret.secretEncrypted()), secret.madeAt());
    }

    // A new secret, in place of the old one. Calls are signed with the new one from now on, so the business's system
    // refuses them until it has the new one too.
    @Transactional
    public WebhookSecretDto rotate() {
        String fresh = newSecret();
        WebhookSecret secret = storedOrNew();
        secret.replace(cipher.encrypt(fresh));
        return new WebhookSecretDto(fresh, secret.madeAt());
    }

    // The X-Hatch-Signature-256 header for a call's body: sha256= and the hex HMAC-SHA256 of the body's UTF-8 bytes,
    // keyed with the secret as the business sees it (whsec_… included), the way Meta signs its webhooks
    @Transactional
    public String signatureOf(String body) {
        String secret = cipher.decrypt(storedOrNew().secretEncrypted());
        return "sha256=" + HexFormat.of().formatHex(hmac(secret, body));
    }

    private WebhookSecret storedOrNew() {
        return repository.findFirstBy().orElseGet(this::makeOne);
    }

    // In its own transaction, so two first uses at once can't both make one: the second hits the unique workspace_id,
    // and takes the first one's instead
    private WebhookSecret makeOne() {
        try {
            return ownTransaction.execute((status) -> repository.saveAndFlush(WebhookSecret.of(cipher.encrypt(newSecret()))));
        } catch (DataIntegrityViolationException alreadyMade) {
            return repository.findFirstBy().orElseThrow(() -> new IllegalStateException("Couldn't make this workspace's webhook secret, and there isn't one", alreadyMade));
        }
    }

    private String newSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        random.nextBytes(bytes);
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static byte[] hmac(String secret, String body) {
        try {
            Mac mac = Mac.getInstance(HMAC);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC));
            return mac.doFinal(body.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException failed) {
            throw new IllegalStateException("Couldn't sign a webhook call with " + HMAC, failed);
        }
    }
}

package com.hatch.connector.webhook;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// Meta calls this without a user, through the gateway. The signature is what proves a request came from Meta.
@RestController
@RequestMapping("/webhooks/meta")
class MetaWebhookController {

    private static final Logger log = LoggerFactory.getLogger(MetaWebhookController.class);

    private final MetaWebhookService webhooks;
    private final MetaSignature signature;

    MetaWebhookController(MetaWebhookService webhooks, MetaSignature signature) {
        this.webhooks = webhooks;
        this.signature = signature;
    }

    @GetMapping
    ResponseEntity<String> verify(@RequestParam("hub.mode") String mode, @RequestParam("hub.verify_token") String verifyToken, @RequestParam("hub.challenge") String challenge) {
        if (!webhooks.acceptsSubscription(mode, verifyToken)) {
            log.warn("Refused Meta's webhook verification: the verify token doesn't match META_VERIFY_TOKEN");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        log.info("Meta verified the webhook URL");
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(challenge);
    }

    // The body stays raw bytes so the signature is checked against exactly what Meta sent
    @PostMapping
    ResponseEntity<Void> receive(@RequestBody byte[] body, @RequestHeader(name = "X-Hub-Signature-256", required = false) String signatureHeader) {
        if (!signature.isValid(body, signatureHeader)) {
            log.warn("Rejected a Meta webhook: its signature doesn't match META_APP_SECRET (is it from another Meta app?)");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        webhooks.handle(body);
        return ResponseEntity.ok().build();
    }
}

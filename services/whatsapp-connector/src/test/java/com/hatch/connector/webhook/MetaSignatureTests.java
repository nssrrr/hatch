package com.hatch.connector.webhook;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hatch.connector.meta.MetaProperties;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class MetaSignatureTests {

    @Test
    void refusesToCheckAnythingWithoutAnAppSecret() {
        MetaSignature signature = new MetaSignature(new MetaProperties("", "some-verify-token", "https://graph.facebook.com", "v27.0"));
        byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> signature.isValid(body, "sha256=abc")).isInstanceOf(IllegalStateException.class).hasMessageContaining("META_APP_SECRET");
    }
}

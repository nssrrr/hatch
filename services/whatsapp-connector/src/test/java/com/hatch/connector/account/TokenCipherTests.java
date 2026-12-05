package com.hatch.connector.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class TokenCipherTests {

    static final String KEY = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";

    private final TokenCipher cipher = new TokenCipher(KEY);

    @Test
    void readsBackWhatItEncrypted() {
        String stored = cipher.encrypt("EAAG-secret-token");
        assertThat(stored).doesNotContain("EAAG-secret-token");
        assertThat(cipher.decrypt(stored)).isEqualTo("EAAG-secret-token");
    }

    @Test
    void encryptsTheSameTokenDifferentlyEachTime() {
        assertThat(cipher.encrypt("EAAG-secret-token")).isNotEqualTo(cipher.encrypt("EAAG-secret-token"));
    }

    @Test
    void cannotReadATokenWithAnotherKey() {
        String stored = cipher.encrypt("EAAG-secret-token");
        TokenCipher otherKey = new TokenCipher("f".repeat(64));
        assertThatThrownBy(() -> otherKey.decrypt(stored)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refusesToWorkWithoutAKey() {
        TokenCipher noKey = new TokenCipher("");
        assertThatThrownBy(() -> noKey.encrypt("EAAG-secret-token")).isInstanceOf(IllegalStateException.class).hasMessageContaining("HATCH_ENCRYPTION_KEY is not set");
    }

    @Test
    void refusesAKeyThatIsTooShort() {
        TokenCipher shortKey = new TokenCipher("abcd");
        assertThatThrownBy(() -> shortKey.encrypt("EAAG-secret-token")).isInstanceOf(IllegalStateException.class).hasMessageContaining("64 hex characters");
    }
}

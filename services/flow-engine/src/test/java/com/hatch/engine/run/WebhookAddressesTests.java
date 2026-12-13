package com.hatch.engine.run;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class WebhookAddressesTests {

    private final WebhookAddresses addresses = new WebhookAddresses(false);

    @Test
    void callsAPublicHttpsAddress() {
        assertThat(addresses.checked("https://8.8.8.8/orders").getHost()).isEqualTo("8.8.8.8");
    }

    @ParameterizedTest
    @ValueSource(strings = { "https://127.0.0.1/", "https://localhost/", "https://10.1.2.3/", "https://172.20.0.5/", "https://192.168.1.10/", "https://169.254.169.254/latest/meta-data", "https://100.64.0.1/", "https://0.0.0.0/", "https://[::1]/", "https://[fd00::1]/", "https://[fe80::1]/", "https://[::ffff:10.0.0.1]/", "https://224.0.0.1/" })
    void refusesAnAddressThatIsntPublic(String url) {
        assertThatThrownBy(() -> addresses.checked(url)).isInstanceOf(WebhookCallFailedException.class).hasMessageContaining("isn't a public address");
    }

    @Test
    void refusesPlainHttp() {
        assertThatThrownBy(() -> addresses.checked("http://8.8.8.8/orders")).isInstanceOf(WebhookCallFailedException.class).hasMessageContaining("isn't https://");
    }

    @Test
    void refusesSomethingThatIsntAWebAddress() {
        assertThatThrownBy(() -> addresses.checked("not an address")).isInstanceOf(WebhookCallFailedException.class).hasMessageContaining("isn't a full web address");
    }

    @Test
    void refusesLocalhostOverHttpOutsideTheTests() {
        assertThatThrownBy(() -> addresses.checked("http://localhost:8083/")).isInstanceOf(WebhookCallFailedException.class);
    }
}

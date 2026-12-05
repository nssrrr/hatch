package com.hatch.simulator;

import com.hatch.simulator.business.Business;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

// The simulator's own Meta app (app secret, where its webhooks go), the page's password, and the pretend businesses.
// The secret and password are empty when not set: there's no default, because one in git would let anyone use them.
@ConfigurationProperties(prefix = "simulator")
public record SimulatorProperties(String appSecret, String password, String webhookUrl, List<Business> businesses) {

    public SimulatorProperties {
        appSecret = appSecret == null ? "" : appSecret;
        password = password == null ? "" : password;
        businesses = businesses == null ? List.of() : businesses;
    }
}

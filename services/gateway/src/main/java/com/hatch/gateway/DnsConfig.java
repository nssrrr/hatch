package com.hatch.gateway;

import java.time.Duration;
import org.springframework.cloud.gateway.config.HttpClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import reactor.netty.http.client.HttpClient;

// Docker's DNS answers with a 10-minute TTL, and Reactor Netty caches each answer that long. A redeploy can give a
// recreated service a new address, and the gateway kept calling the old one for up to 10 minutes (003, Bugs fixed).
// Five seconds follows a redeploy and still saves a lookup on nearly every request.
@Configuration
public class DnsConfig {

    static final Duration DNS_CACHE_TIME_TO_LIVE = Duration.ofSeconds(5);

    // For the client Spring Cloud Gateway routes every request with, WebSockets included
    @Bean
    HttpClientCustomizer shortDnsCache() {
        return DnsConfig::withShortDnsCache;
    }

    // For the gateway's own calls to the services, like MembershipClient's
    public static HttpClient withShortDnsCache(HttpClient httpClient) {
        return httpClient.resolver((resolver) -> resolver.cacheMaxTimeToLive(DNS_CACHE_TIME_TO_LIVE));
    }
}

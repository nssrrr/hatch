package com.hatch.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@SpringBootTest
class GatewayRoutesTests {

    private final RouteLocator routeLocator;

    GatewayRoutesTests(@Autowired RouteLocator routeLocator) {
        this.routeLocator = routeLocator;
    }

    @Test
    void sendsStatusChecksToTheRightPart() {
        assertThat(targetOf("/api/status/gateway")).hasToString("forward:/actuator/health");
        assertThat(targetOf("/api/status/platform")).hasToString("http://localhost:8081");
        assertThat(targetOf("/api/status/connector")).hasToString("http://localhost:8082");
        assertThat(targetOf("/api/status/engine")).hasToString("http://localhost:8083");
        assertThat(targetOf("/api/status/inbox")).hasToString("http://localhost:8084");
    }

    @Test
    void sendsApiCallsToTheServiceThatOwnsThem() {
        assertThat(targetOf("/api/flows/42")).hasToString("http://localhost:8081");
        assertThat(targetOf("/api/invites/accept")).hasToString("http://localhost:8081");
        assertThat(targetOf("/api/templates")).hasToString("http://localhost:8082");
        assertThat(targetOf("/webhooks/meta")).hasToString("http://localhost:8082");
        assertThat(targetOf("/api/runs/7")).hasToString("http://localhost:8083");
        assertThat(targetOf("/api/inbox/conversations")).hasToString("http://localhost:8084");
        assertThat(targetOf("/ws/inbox")).hasToString("ws://localhost:8084");
    }

    // The first route whose predicates match the path wins, the same way the gateway picks one for a real request
    private URI targetOf(String path) {
        for (Route route : routeLocator.getRoutes().toIterable()) {
            ServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get(path));
            Boolean matches = Mono.from(route.getPredicate().apply(exchange)).block();
            if (!Boolean.TRUE.equals(matches)) continue;
            return route.getUri();
        }
        throw new AssertionError("No gateway route matches " + path);
    }
}

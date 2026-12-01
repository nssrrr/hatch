package com.hatch.gateway;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;

@SpringBootTest
class GatewayRoutesTests {

    private final RouteLocator routeLocator;

    GatewayRoutesTests(@Autowired RouteLocator routeLocator) {
        this.routeLocator = routeLocator;
    }

    @Test
    void routesStatusChecksToEveryService() {
        assertThat(routeIds()).contains("gateway-status", "platform-status", "connector-status", "engine-status", "inbox-status");
    }

    @Test
    void routesApisToEveryService() {
        assertThat(routeIds()).contains("platform-api", "connector-api", "engine-api", "inbox-api", "inbox-websocket");
    }

    private List<String> routeIds() {
        return routeLocator.getRoutes().map(Route::getId).collectList().block();
    }
}

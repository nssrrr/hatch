package com.hatch.gateway.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.ClientAuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.server.WebSession;
import reactor.core.publisher.Mono;

// Keycloak's login can end while the gateway's session lives on: every request keeps the session alive, even the status
// page's checks. Then the user's token can't be refreshed, and Spring answers 500, then redirects to Keycloak, which a
// fetch can't follow, so the app showed the status page. This ends the session and answers 401, like a call without one,
// so the app sends the user to sign in.
// Order 0: inside Spring Security's filters (-100), whose own redirect would catch the failure first, and around
// WorkspaceMembershipFilter (last), which gets the token through the same client manager as TokenRelay.
@Component
@Order(0)
class EndedLoginFilter implements WebFilter {

    private static final Logger log = LoggerFactory.getLogger(EndedLoginFilter.class);

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        return chain.filter(exchange).onErrorResume(ClientAuthorizationException.class, (failure) -> signOut(exchange, failure));
    }

    private static Mono<Void> signOut(ServerWebExchange exchange, ClientAuthorizationException failure) {
        log.info("Ended the session behind {} {}: Keycloak's login has ended ({})", exchange.getRequest().getMethod(), exchange.getRequest().getPath(), failure.getError().getErrorCode());
        exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
        return exchange.getSession().flatMap(WebSession::invalidate).then(exchange.getResponse().setComplete());
    }
}

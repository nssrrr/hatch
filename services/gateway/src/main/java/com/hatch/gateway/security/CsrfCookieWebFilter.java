package com.hatch.gateway.security;

import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

// Spring only writes the XSRF-TOKEN cookie when something reads the token. Reading it on every request makes sure the
// Angular app always has a cookie to send back as the X-XSRF-TOKEN header.
class CsrfCookieWebFilter implements WebFilter {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        Mono<CsrfToken> token = exchange.getAttribute(CsrfToken.class.getName());
        if (token == null) return chain.filter(exchange);
        return token.then(chain.filter(exchange));
    }
}

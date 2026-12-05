package com.hatch.gateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.client.oidc.web.server.logout.OidcClientInitiatedServerLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.server.DefaultServerOAuth2AuthorizationRequestResolver;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.HttpStatusServerEntryPoint;
import org.springframework.security.web.server.csrf.CookieServerCsrfTokenRepository;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.server.util.matcher.NegatedServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.PathPatternParserServerWebExchangeMatcher;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;

// The gateway is the OAuth2 client: it runs the Keycloak login, keeps the tokens in its session and gives the browser
// only an HttpOnly session cookie. Every login path lives under /api/auth (see decisions.md).
@Configuration
public class SecurityConfig {

    static final String LOGIN_PATH = "/api/auth/login/{registrationId}";
    static final String CALLBACK_PATH = "/api/auth/callback/{registrationId}";
    static final String LOGOUT_PATH = "/api/auth/logout";
    private static final String[] PUBLIC_PATHS = { "/api/status/**", "/webhooks/**", "/actuator/health" };

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http, ReactiveClientRegistrationRepository registrations) {
        http.authorizeExchange((exchanges) -> exchanges.pathMatchers(PUBLIC_PATHS).permitAll().anyExchange().authenticated());
        http.oauth2Login((login) -> login.authorizationRequestResolver(loginRequestResolver(registrations)).authenticationMatcher(new PathPatternParserServerWebExchangeMatcher(CALLBACK_PATH)));
        // API calls without a session get a plain 401, so the Angular app decides when to send the user to the login page
        http.exceptionHandling((handling) -> handling.authenticationEntryPoint(new HttpStatusServerEntryPoint(HttpStatus.UNAUTHORIZED)));
        http.logout((logout) -> logout.logoutUrl(LOGOUT_PATH).logoutSuccessHandler(keycloakLogout(registrations)));
        http.csrf((csrf) -> csrf.csrfTokenRepository(CookieServerCsrfTokenRepository.withHttpOnlyFalse()).csrfTokenRequestHandler(new ServerCsrfTokenRequestAttributeHandler()).requireCsrfProtectionMatcher(csrfProtectedRequests()));
        http.addFilterAfter(new CsrfCookieWebFilter(), SecurityWebFiltersOrder.CSRF);
        return http.build();
    }

    private DefaultServerOAuth2AuthorizationRequestResolver loginRequestResolver(ReactiveClientRegistrationRepository registrations) {
        DefaultServerOAuth2AuthorizationRequestResolver resolver = new DefaultServerOAuth2AuthorizationRequestResolver(registrations, new PathPatternParserServerWebExchangeMatcher(LOGIN_PATH));
        resolver.setAuthorizationRequestCustomizer(OAuth2AuthorizationRequestCustomizers.withPkce());
        return resolver;
    }

    // Ends the Keycloak session too, then sends the browser back to the app
    private OidcClientInitiatedServerLogoutSuccessHandler keycloakLogout(ReactiveClientRegistrationRepository registrations) {
        OidcClientInitiatedServerLogoutSuccessHandler handler = new OidcClientInitiatedServerLogoutSuccessHandler(registrations);
        handler.setPostLogoutRedirectUri("{baseUrl}/");
        return handler;
    }

    // Every request that changes something needs the CSRF token, except Meta's webhook, which has no browser behind it
    private NegatedServerWebExchangeMatcher csrfProtectedRequests() {
        return new NegatedServerWebExchangeMatcher(ServerWebExchangeMatchers.matchers(ServerWebExchangeMatchers.pathMatchers(HttpMethod.GET, "/**"), ServerWebExchangeMatchers.pathMatchers("/webhooks/**")));
    }
}

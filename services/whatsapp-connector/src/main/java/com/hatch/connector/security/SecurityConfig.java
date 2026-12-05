package com.hatch.connector.security;

import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfig {

    // Requests only arrive through the gateway, which relays the signed-in user's Keycloak access token.
    // No sessions and no CSRF here: there are no cookies to forge, and the gateway checks CSRF for the browser.
    // Meta's webhook has no user behind it. It's open here and checks Meta's signature itself (MetaSignature).
    // Error pages are open too, so a request without a token that fails (a webhook) gets its real 500, not a 401.
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests((requests) -> requests.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll());
        http.authorizeHttpRequests((requests) -> requests.requestMatchers("/actuator/health", "/webhooks/meta").permitAll().anyRequest().authenticated());
        http.oauth2ResourceServer((server) -> server.jwt(Customizer.withDefaults()));
        http.sessionManagement((session) -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        http.csrf((csrf) -> csrf.disable());
        return http.build();
    }
}

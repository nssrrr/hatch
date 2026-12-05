package com.hatch.gateway.security;

import java.util.Map;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;

// Built by hand instead of from Keycloak's discovery document: inside Docker the gateway reaches Keycloak at a
// different address than the browser does, and discovery would then fail its own issuer check.
@Configuration
@EnableConfigurationProperties(KeycloakProperties.class)
public class KeycloakClientConfig {

    public static final String REGISTRATION_ID = "keycloak";

    @Bean
    ReactiveClientRegistrationRepository clientRegistrations(KeycloakProperties keycloak) {
        String browserUrl = keycloak.publicRealmUrl() + "/protocol/openid-connect";
        String backchannelUrl = keycloak.internalRealmUrl() + "/protocol/openid-connect";
        ClientRegistration.Builder registration = ClientRegistration.withRegistrationId(REGISTRATION_ID);
        registration.clientId(keycloak.clientId());
        registration.clientSecret(keycloak.clientSecret());
        registration.authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE);
        registration.redirectUri("{baseUrl}/api/auth/callback/{registrationId}");
        registration.scope("openid", "profile", "email");
        registration.issuerUri(keycloak.publicRealmUrl());
        registration.authorizationUri(browserUrl + "/auth");
        registration.tokenUri(backchannelUrl + "/token");
        registration.jwkSetUri(backchannelUrl + "/certs");
        registration.userInfoUri(backchannelUrl + "/userinfo");
        registration.userNameAttributeName("preferred_username");
        registration.providerConfigurationMetadata(Map.of("end_session_endpoint", browserUrl + "/logout"));
        return new InMemoryReactiveClientRegistrationRepository(registration.build());
    }
}

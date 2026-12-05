package com.hatch.gateway.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

// The browser reaches Keycloak at publicUrl; the gateway's own calls go to internalUrl. Tokens always carry the public issuer.
@ConfigurationProperties(prefix = "hatch.keycloak")
public record KeycloakProperties(String publicUrl, String internalUrl, String realm, String clientId, String clientSecret) {

    public String publicRealmUrl() {
        return publicUrl + "/realms/" + realm;
    }

    public String internalRealmUrl() {
        return internalUrl + "/realms/" + realm;
    }
}

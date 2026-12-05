package com.hatch.platform.me;

import org.springframework.security.oauth2.jwt.Jwt;

// Who is signed in, read from their Keycloak access token. Keeps the token type out of the service.
public record SignedInUser(String keycloakId, String name, String givenName, String email) {

    static SignedInUser from(Jwt token) {
        String email = token.getClaimAsString("email");
        String name = token.getClaimAsString("name");
        return new SignedInUser(token.getSubject(), name == null ? email : name, token.getClaimAsString("given_name"), email);
    }
}

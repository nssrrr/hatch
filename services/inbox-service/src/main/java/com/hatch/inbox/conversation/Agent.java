package com.hatch.inbox.conversation;

import org.springframework.security.oauth2.jwt.Jwt;

// The signed-in person replying from the inbox, from their Keycloak access token. Their name is copied onto each reply,
// so the history keeps showing who sent what. Keycloak leaves name out for users without a first or last name.
record Agent(String id, String name) {

    static Agent from(Jwt token) {
        String name = token.getClaimAsString("name");
        return new Agent(token.getSubject(), name != null ? name : token.getClaimAsString("preferred_username"));
    }
}

package com.hatch.connector.meta;

import org.springframework.boot.context.properties.ConfigurationProperties;

// Hatch's one Meta app (see decisions.md). The app secret and verify token come from the server's .env and are empty when
// not set: there's no default, because a default in git would let anyone sign a webhook.
// The Graph API version lives here only, so moving to a newer one is a one-line change.
@ConfigurationProperties(prefix = "hatch.meta")
public record MetaProperties(String appSecret, String verifyToken, String graphUrl, String graphApiVersion) {
}

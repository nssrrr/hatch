package com.hatch.gateway.workspace;

import com.hatch.gateway.DnsConfig;
import com.hatch.gateway.security.KeycloakClientConfig;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;

// Asks platform-service whether the signed-in user belongs to a workspace, using the user's own access token
@Component
public class MembershipClient {

    private final WebClient platform;
    private final ReactiveOAuth2AuthorizedClientManager authorizedClients;

    // Spring Boot 4 only provides a WebClient.Builder bean with its separate WebClient module, which the gateway doesn't need otherwise
    public MembershipClient(@Value("${hatch.services.platform}") String platformUrl, ReactiveOAuth2AuthorizedClientManager authorizedClients) {
        ReactorClientHttpConnector connector = new ReactorClientHttpConnector(DnsConfig.withShortDnsCache(HttpClient.create()));
        WebClient.Builder builder = WebClient.builder().clientConnector(connector);
        this.platform = builder.baseUrl(platformUrl).build();
        this.authorizedClients = authorizedClients;
    }

    public Mono<Boolean> isMember(OAuth2AuthenticationToken user, UUID workspaceId, ServerWebExchange exchange) {
        return accessTokenOf(user, exchange).flatMap((accessToken) -> askPlatform(accessToken, workspaceId));
    }

    // The same client manager TokenRelay uses, so an expired access token gets refreshed here too
    private Mono<String> accessTokenOf(OAuth2AuthenticationToken user, ServerWebExchange exchange) {
        OAuth2AuthorizeRequest.Builder request = OAuth2AuthorizeRequest.withClientRegistrationId(KeycloakClientConfig.REGISTRATION_ID);
        request.principal(user);
        request.attribute(ServerWebExchange.class.getName(), exchange);
        return authorizedClients.authorize(request.build()).map((client) -> accessTokenValue(client));
    }

    private Mono<Boolean> askPlatform(String accessToken, UUID workspaceId) {
        WebClient.RequestHeadersSpec<?> request = platform.get().uri("/internal/memberships?workspace={id}", workspaceId);
        return request.headers((headers) -> headers.setBearerAuth(accessToken)).exchangeToMono(this::toMembership);
    }

    // Any other status is a failure, never "not a member"
    private Mono<Boolean> toMembership(ClientResponse response) {
        HttpStatusCode status = response.statusCode();
        if (status.is2xxSuccessful()) return Mono.just(true);
        if (status.isSameCodeAs(HttpStatus.NOT_FOUND)) return Mono.just(false);
        return response.createError();
    }

    private static String accessTokenValue(OAuth2AuthorizedClient client) {
        return client.getAccessToken().getTokenValue();
    }
}

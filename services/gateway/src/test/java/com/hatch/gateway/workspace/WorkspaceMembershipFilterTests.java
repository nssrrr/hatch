package com.hatch.gateway.workspace;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

class WorkspaceMembershipFilterTests {

    private static final UUID WORKSPACE = UUID.randomUUID();

    private final MembershipClient memberships = mock(MembershipClient.class);
    private final MovableClock clock = new MovableClock();
    private final WorkspaceMembershipFilter filter = new WorkspaceMembershipFilter(memberships, clock);
    private final AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
    private final WebFilterChain chain = (exchange) -> Mono.fromRunnable(() -> forwarded.set(exchange));

    @Test
    void letsAMemberThroughWithTheirWorkspace() {
        givenMember(true);
        MockServerWebExchange exchange = requestFor("/api/flows", WORKSPACE.toString());
        filter.filter(exchange, chain).block();
        assertThat(forwardedWorkspaceHeader()).isEqualTo(WORKSPACE.toString());
    }

    @Test
    void refusesSomeoneWhoIsNotAMember() {
        givenMember(false);
        MockServerWebExchange exchange = requestFor("/api/flows", WORKSPACE.toString());
        filter.filter(exchange, chain).block();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(forwarded.get()).isNull();
    }

    @Test
    void refusesSomethingThatIsNotAWorkspaceId() {
        MockServerWebExchange exchange = requestFor("/api/flows", "not-a-uuid");
        filter.filter(exchange, chain).block();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(memberships, never()).isMember(any(), any(), any());
    }

    @Test
    void asksPlatformOnceWhileTheMembershipIsCached() {
        givenMember(true);
        filter.filter(requestFor("/api/flows", WORKSPACE.toString()), chain).block();
        filter.filter(requestFor("/api/flows", WORKSPACE.toString()), chain).block();
        verify(memberships, times(1)).isMember(any(), eq(WORKSPACE), any());
    }

    @Test
    void asksPlatformAgainOnceTheCacheExpires() {
        givenMember(true);
        filter.filter(requestFor("/api/flows", WORKSPACE.toString()), chain).block();
        clock.advance(MembershipCache.CONFIRMED_FOR.plusSeconds(1));
        filter.filter(requestFor("/api/flows", WORKSPACE.toString()), chain).block();
        verify(memberships, times(2)).isMember(any(), eq(WORKSPACE), any());
    }

    @ParameterizedTest
    @ValueSource(strings = { "/api/me", "/api/status/platform", "/webhooks/meta" })
    void removesTheHeaderWhereNoWorkspaceIsChecked(String path) {
        filter.filter(requestFor(path, WORKSPACE.toString()), chain).block();
        assertThat(forwarded.get()).isNotNull();
        assertThat(forwardedWorkspaceHeader()).isNull();
        verify(memberships, never()).isMember(any(), any(), any());
    }

    @Test
    void leavesRequestsWithoutAWorkspaceAlone() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/flows"));
        filter.filter(exchange, chain).block();
        assertThat(forwarded.get()).isSameAs(exchange);
    }

    @Test
    void takesAWebSocketsWorkspaceFromTheQueryAndPassesItOnAsTheHeader() {
        givenMember(true);
        filter.filter(webSocketFor(WORKSPACE.toString()), chain).block();
        assertThat(forwardedWorkspaceHeader()).isEqualTo(WORKSPACE.toString());
    }

    @Test
    void refusesAWebSocketForAWorkspaceTheUserIsNotIn() {
        givenMember(false);
        MockServerWebExchange exchange = webSocketFor(WORKSPACE.toString());
        filter.filter(exchange, chain).block();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(forwarded.get()).isNull();
    }

    @Test
    void ignoresTheWorkspaceParameterOutsideWebSockets() {
        MockServerHttpRequest request = MockServerHttpRequest.get("/api/flows").queryParam(WorkspaceMembershipFilter.WORKSPACE_PARAMETER, WORKSPACE.toString()).build();
        filter.filter(MockServerWebExchange.builder(request).principal(signedInUser()).build(), chain).block();
        assertThat(forwardedWorkspaceHeader()).isNull();
        verify(memberships, never()).isMember(any(), any(), any());
    }

    @Test
    void treatsAFailingPlatformAsAnErrorNotAsNotAMember() {
        given(memberships.isMember(any(), any(), any())).willReturn(Mono.error(new IllegalStateException("platform-service is down")));
        MockServerWebExchange exchange = requestFor("/api/flows", WORKSPACE.toString());
        assertThatThrownBy(() -> filter.filter(exchange, chain).block()).hasMessageContaining("platform-service is down");
        assertThat(forwarded.get()).isNull();
    }

    private void givenMember(boolean member) {
        given(memberships.isMember(any(), eq(WORKSPACE), any())).willReturn(Mono.just(member));
    }

    private String forwardedWorkspaceHeader() {
        return forwarded.get().getRequest().getHeaders().getFirst(WorkspaceMembershipFilter.WORKSPACE_HEADER);
    }

    // A browser opening the inbox socket: it can't set headers, so the workspace comes as a query parameter
    private static MockServerWebExchange webSocketFor(String workspace) {
        MockServerHttpRequest request = MockServerHttpRequest.get("/ws/inbox").queryParam(WorkspaceMembershipFilter.WORKSPACE_PARAMETER, workspace).build();
        return MockServerWebExchange.builder(request).principal(signedInUser()).build();
    }

    private static MockServerWebExchange requestFor(String path, String workspaceHeader) {
        MockServerHttpRequest request = MockServerHttpRequest.get(path).header(WorkspaceMembershipFilter.WORKSPACE_HEADER, workspaceHeader).build();
        return MockServerWebExchange.builder(request).principal(signedInUser()).build();
    }

    private static OAuth2AuthenticationToken signedInUser() {
        DefaultOAuth2User user = new DefaultOAuth2User(AuthorityUtils.createAuthorityList("OIDC_USER"), Map.of("preferred_username", "demo@hatch.test"), "preferred_username");
        return new OAuth2AuthenticationToken(user, user.getAuthorities(), "keycloak");
    }

    private static class MovableClock extends Clock {

        private Instant now = Instant.parse("2026-12-01T12:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}

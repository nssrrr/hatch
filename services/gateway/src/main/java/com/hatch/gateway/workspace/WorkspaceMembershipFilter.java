package com.hatch.gateway.workspace;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.PathContainer;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import reactor.core.publisher.Mono;

// The SPA sends the current workspace as X-Workspace-Id. On calls that reach a service, the gateway checks the signed-in
// user belongs to it (403 if not, 400 if it isn't a workspace ID). Everywhere else the header is removed, so a service
// can trust any X-Workspace-Id it receives. See decisions.md, "The gateway checks workspace membership".
// Browsers can't set headers on a WebSocket, so on /ws/** the SPA sends ?workspace= instead. It becomes the header before
// the check, so services only ever see one way of passing it.
@Component
public class WorkspaceMembershipFilter implements WebFilter {

    public static final String WORKSPACE_HEADER = "X-Workspace-Id";
    public static final String WORKSPACE_PARAMETER = "workspace";

    private static final List<PathPattern> WORKSPACE_SCOPED = patterns("/api/**", "/ws/**");
    private static final List<PathPattern> NOT_WORKSPACE_SCOPED = patterns("/api/me", "/api/status/**", "/api/auth/**");
    private static final List<PathPattern> WEBSOCKETS = patterns("/ws/**");

    private final MembershipClient memberships;
    private final MembershipCache cache;

    @Autowired
    public WorkspaceMembershipFilter(MembershipClient memberships) {
        this(memberships, Clock.systemUTC());
    }

    // For tests, which move the clock to check the cache expires
    WorkspaceMembershipFilter(MembershipClient memberships, Clock clock) {
        this.memberships = memberships;
        this.cache = new MembershipCache(clock);
    }

    @Override
    public Mono<Void> filter(ServerWebExchange original, WebFilterChain chain) {
        ServerWebExchange exchange = withWebSocketWorkspaceAsHeader(original);
        String workspaceHeader = exchange.getRequest().getHeaders().getFirst(WORKSPACE_HEADER);
        if (workspaceHeader == null) return chain.filter(exchange);
        if (!isWorkspaceScoped(exchange)) return chain.filter(withoutWorkspaceHeader(exchange));
        UUID workspaceId = parseWorkspaceId(workspaceHeader);
        if (workspaceId == null) return reject(exchange, HttpStatus.BAD_REQUEST);
        Mono<Boolean> allowed = exchange.getPrincipal().cast(OAuth2AuthenticationToken.class).flatMap((user) -> isMember(user, workspaceId, exchange));
        return allowed.defaultIfEmpty(false).flatMap((member) -> continueIfMember(member, exchange, chain));
    }

    private Mono<Boolean> isMember(OAuth2AuthenticationToken user, UUID workspaceId, ServerWebExchange exchange) {
        if (cache.isConfirmed(user.getName(), workspaceId)) return Mono.just(true);
        return memberships.isMember(user, workspaceId, exchange).doOnNext((member) -> rememberIfMember(member, user.getName(), workspaceId));
    }

    private void rememberIfMember(boolean member, String userName, UUID workspaceId) {
        if (!member) return;
        cache.confirm(userName, workspaceId);
    }

    private static Mono<Void> continueIfMember(boolean member, ServerWebExchange exchange, WebFilterChain chain) {
        if (member) return chain.filter(exchange);
        return reject(exchange, HttpStatus.FORBIDDEN);
    }

    private static boolean isWorkspaceScoped(ServerWebExchange exchange) {
        PathContainer path = exchange.getRequest().getPath().pathWithinApplication();
        if (matchesAny(NOT_WORKSPACE_SCOPED, path)) return false;
        return matchesAny(WORKSPACE_SCOPED, path);
    }

    // A header the SPA did send wins over the parameter
    private static ServerWebExchange withWebSocketWorkspaceAsHeader(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest();
        String workspace = request.getQueryParams().getFirst(WORKSPACE_PARAMETER);
        if (workspace == null) return exchange;
        if (request.getHeaders().getFirst(WORKSPACE_HEADER) != null) return exchange;
        if (!matchesAny(WEBSOCKETS, request.getPath().pathWithinApplication())) return exchange;
        ServerHttpRequest withHeader = request.mutate().header(WORKSPACE_HEADER, workspace).build();
        return exchange.mutate().request(withHeader).build();
    }

    private static ServerWebExchange withoutWorkspaceHeader(ServerWebExchange exchange) {
        ServerHttpRequest request = exchange.getRequest().mutate().headers((headers) -> headers.remove(WORKSPACE_HEADER)).build();
        return exchange.mutate().request(request).build();
    }

    private static UUID parseWorkspaceId(String header) {
        try {
            return UUID.fromString(header);
        } catch (IllegalArgumentException notAUuid) {
            return null;
        }
    }

    private static Mono<Void> reject(ServerWebExchange exchange, HttpStatus status) {
        exchange.getResponse().setStatusCode(status);
        return exchange.getResponse().setComplete();
    }

    private static boolean matchesAny(List<PathPattern> patterns, PathContainer path) {
        for (PathPattern pattern : patterns) {
            if (pattern.matches(path)) return true;
        }
        return false;
    }

    private static List<PathPattern> patterns(String... paths) {
        List<PathPattern> parsed = new ArrayList<>();
        for (String path : paths) parsed.add(PathPatternParser.defaultInstance.parse(path));
        return List.copyOf(parsed);
    }
}

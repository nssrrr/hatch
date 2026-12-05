package com.hatch.gateway.workspace;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// Remembers confirmed memberships for 60 seconds, so platform-service isn't asked on every request.
// Only "yes" answers are cached: a refused workspace is asked again every time. A removed member keeps access for up to a minute.
class MembershipCache {

    static final Duration CONFIRMED_FOR = Duration.ofSeconds(60);

    private final Map<String, Instant> confirmedUntil = new ConcurrentHashMap<>();
    private final Clock clock;

    MembershipCache(Clock clock) {
        this.clock = clock;
    }

    boolean isConfirmed(String userName, UUID workspaceId) {
        String key = key(userName, workspaceId);
        Instant until = confirmedUntil.get(key);
        if (until == null) return false;
        if (until.isAfter(clock.instant())) return true;
        confirmedUntil.remove(key);
        return false;
    }

    void confirm(String userName, UUID workspaceId) {
        confirmedUntil.put(key(userName, workspaceId), clock.instant().plus(CONFIRMED_FOR));
    }

    private static String key(String userName, UUID workspaceId) {
        return userName + "|" + workspaceId;
    }
}

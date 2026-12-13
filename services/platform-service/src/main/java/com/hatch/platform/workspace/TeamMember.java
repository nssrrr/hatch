package com.hatch.platform.workspace;

import java.time.Instant;
import java.util.UUID;

// Someone on a workspace's team, as the Team card lists them. userId is Hatch's user ID, the same as /api/me's id.
public record TeamMember(UUID userId, String name, String email, Role role, Instant joinedAt) {
}

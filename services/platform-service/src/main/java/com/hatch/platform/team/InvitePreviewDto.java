package com.hatch.platform.team;

import java.time.Instant;

// What the join page shows before someone accepts: who invited them, to which workspace, and for which address
record InvitePreviewDto(String workspaceName, String invitedBy, String email, Instant expiresAt) {
}

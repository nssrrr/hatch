package com.hatch.platform.team;

import java.util.UUID;

// The workspace someone just joined, so the app can switch to it
record JoinedWorkspaceDto(UUID workspaceId, String workspaceName) {
}

package com.hatch.platform.workspace;

import jakarta.persistence.Embeddable;
import java.util.UUID;

@Embeddable
public record WorkspaceMemberId(UUID workspaceId, UUID userId) {
}

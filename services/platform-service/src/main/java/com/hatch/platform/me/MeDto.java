package com.hatch.platform.me;

import com.hatch.platform.workspace.WorkspaceSummary;
import java.util.List;
import java.util.UUID;

// The signed-in user as the Angular app sees them, with every workspace they belong to (personal one first)
public record MeDto(UUID id, String name, String email, List<WorkspaceSummary> workspaces) {
}

package com.hatch.platform.workspace;

import java.util.UUID;

// One workspace a user belongs to, and their role in it
public record WorkspaceSummary(UUID id, String name, Role role) {
}

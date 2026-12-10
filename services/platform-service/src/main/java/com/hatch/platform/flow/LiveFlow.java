package com.hatch.platform.flow;

import java.util.UUID;

// Another bot that's live in the workspace, with the definition of its live version. Publishing reads its keywords.
record LiveFlow(UUID flowId, String name, String definition) {
}

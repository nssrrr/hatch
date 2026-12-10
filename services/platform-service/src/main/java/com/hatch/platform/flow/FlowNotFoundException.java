package com.hatch.platform.flow;

import java.util.UUID;

// Also what another workspace's flow looks like: the tenant filter hides it
public class FlowNotFoundException extends RuntimeException {

    FlowNotFoundException(UUID flowId) {
        super("No flow " + flowId + " in this workspace");
    }
}

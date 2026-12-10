package com.hatch.platform.flow;

import com.hatch.events.flow.FlowDefinition;

// The builder's autosave: the whole draft every time. Steps of an unknown type fail to parse, so they never get stored.
record SaveFlowRequest(String name, FlowDefinition definition) {
}

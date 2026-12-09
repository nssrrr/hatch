package com.hatch.connector.meta;

import com.fasterxml.jackson.annotation.JsonProperty;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;

// One message template of a WhatsApp Business Account, as Meta's Graph API lists it. components stays Meta's own JSON,
// because Hatch stores it as it is. rejectedReason is "NONE" for a template that isn't rejected.
public record MetaTemplate(String id, String name, String language, String status, String category, @JsonProperty("rejected_reason") String rejectedReason, JsonNode components) {

    public MetaTemplate {
        components = components == null ? JsonNodeFactory.instance.arrayNode() : components;
    }
}

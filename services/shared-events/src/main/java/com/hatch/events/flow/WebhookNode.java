package com.hatch.events.flow;

import java.util.List;

// Sends what the run knows (the contact and its variables) to the business's own system: a POST of JSON to url, an
// https:// address that platform-service checks at publish and the engine checks again on every call. The run sleeps on
// this node until the call answers. Outputs: worked for a 2xx answer, didntWork for anything else, including no answer.
// saves (013, slice 2) keep values from a JSON answer that worked as variables.
public record WebhookNode(String id, Position position, String url, List<Save> saves) implements FlowNode {

    public static final String WORKED = "worked";
    public static final String DIDNT_WORK = "didntWork";

    public WebhookNode {
        url = url == null ? "" : url;
        saves = saves == null ? List.of() : saves;
    }

    // Keeps the value at path in the answer under variable. path is names and list positions between dots:
    // "order.status", "items.0.name".
    public record Save(String path, String variable) {
    }
}

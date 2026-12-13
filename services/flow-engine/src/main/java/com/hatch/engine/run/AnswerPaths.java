package com.hatch.engine.run;

import com.hatch.events.flow.WebhookNode.Save;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Reads the values a Webhook step saves out of its system's JSON answer. A path is names and list positions between
// dots: "order.status", "items.0.name". Text, numbers and true/false are kept as text, an object or a list as its JSON.
// A path that leads nowhere, or to null, keeps nothing, and so does an answer that isn't JSON: the bot builder can check
// for an empty value with a Condition.
final class AnswerPaths {

    private AnswerPaths() {
    }

    static Map<String, String> kept(byte[] answer, List<Save> saves, JsonMapper jsonMapper) {
        Map<String, String> kept = new LinkedHashMap<>();
        if (saves.isEmpty()) return kept;
        JsonNode root = parsedOrNull(answer, jsonMapper);
        if (root == null) return kept;
        for (Save save : saves) {
            JsonNode value = at(root, save.path());
            if (value == null || value.isNull() || value.isMissingNode()) continue;
            kept.put(save.variable(), value.isValueNode() ? value.asString() : value.toString());
        }
        return kept;
    }

    private static JsonNode at(JsonNode root, String path) {
        JsonNode node = root;
        for (String key : path.strip().split("\\.")) {
            if (node == null) return null;
            node = node.isArray() ? itemAt(node, key) : node.get(key);
        }
        return node;
    }

    private static JsonNode itemAt(JsonNode list, String key) {
        if (!key.matches("\\d{1,9}")) return null;
        return list.get(Integer.parseInt(key));
    }

    private static JsonNode parsedOrNull(byte[] answer, JsonMapper jsonMapper) {
        if (answer.length == 0) return null;
        try {
            return jsonMapper.readTree(answer);
        } catch (JacksonException notJson) {
            return null;
        }
    }
}

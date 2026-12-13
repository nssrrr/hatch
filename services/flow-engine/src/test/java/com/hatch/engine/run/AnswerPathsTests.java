package com.hatch.engine.run;

import static org.assertj.core.api.Assertions.assertThat;

import com.hatch.events.flow.WebhookNode.Save;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class AnswerPathsTests {

    private static final String ORDER = "{\"order\": {\"status\": \"ready\", \"paid\": true, \"total\": 12.5, \"note\": null, \"items\": [{\"name\": \"rye\"}, {\"name\": \"sourdough\"}], \"shop\": {\"town\": \"Leeds\"}}}";

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void keepsTextNumbersAndTrueFalseAsText() {
        Map<String, String> kept = kept(ORDER, new Save("order.status", "status"), new Save("order.total", "total"), new Save("order.paid", "paid"));
        assertThat(kept).containsExactly(Map.entry("status", "ready"), Map.entry("total", "12.5"), Map.entry("paid", "true"));
    }

    @Test
    void readsAPlaceInAList() {
        assertThat(kept(ORDER, new Save("order.items.1.name", "second"))).containsExactly(Map.entry("second", "sourdough"));
    }

    @Test
    void keepsAnObjectAsItsJson() {
        assertThat(kept(ORDER, new Save("order.shop", "shop"))).containsExactly(Map.entry("shop", "{\"town\":\"Leeds\"}"));
    }

    @Test
    void keepsNothingForAPathThatLeadsNowhere() {
        assertThat(kept(ORDER, new Save("order.missing.deeper", "a"), new Save("order.items.9.name", "b"), new Save("order.items.first", "c"), new Save("order.note", "d"))).isEmpty();
    }

    @Test
    void keepsNothingFromAnAnswerThatIsntJson() {
        assertThat(kept("Thanks!", new Save("order.status", "status"))).isEmpty();
    }

    @Test
    void keepsNothingFromAnEmptyAnswer() {
        assertThat(kept("", new Save("order.status", "status"))).isEmpty();
    }

    private Map<String, String> kept(String answer, Save... saves) {
        return AnswerPaths.kept(answer.getBytes(StandardCharsets.UTF_8), List.of(saves), jsonMapper);
    }
}

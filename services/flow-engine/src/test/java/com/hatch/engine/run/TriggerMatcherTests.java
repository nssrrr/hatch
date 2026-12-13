package com.hatch.engine.run;

import static org.assertj.core.api.Assertions.assertThat;

import com.hatch.engine.flow.PublishedFlow;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.Keyword.Match;
import com.hatch.events.flow.Position;
import com.hatch.events.flow.TriggerNode;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class TriggerMatcherTests {

    @Test
    void matchesAKeywordThatIsTheWholeMessage() {
        PublishedFlow welcome = flow("Welcome Bot", new Keyword("hi", Match.EXACT));
        assertThat(TriggerMatcher.match("hi", List.of(welcome))).contains(welcome);
    }

    @Test
    void ignoresCaseAndTheSpacesAroundTheMessage() {
        PublishedFlow welcome = flow("Welcome Bot", new Keyword("Hi", Match.EXACT));
        assertThat(TriggerMatcher.match("  HI \n", List.of(welcome))).contains(welcome);
    }

    @Test
    void needsAWholeMessageKeywordToBeTheWholeMessage() {
        PublishedFlow welcome = flow("Welcome Bot", new Keyword("hi", Match.EXACT));
        assertThat(TriggerMatcher.match("hi there", List.of(welcome))).isEmpty();
    }

    @Test
    void matchesAPartKeywordAnywhereInTheMessage() {
        PublishedFlow prices = flow("Prices", new Keyword("price", Match.CONTAINS));
        assertThat(TriggerMatcher.match("What's the PRICE of a loaf?", List.of(prices))).contains(prices);
    }

    @Test
    void prefersAWholeMessageKeywordToAPartOneInAnEarlierFlow() {
        PublishedFlow prices = flow("Prices", new Keyword("price", Match.CONTAINS));
        PublishedFlow priceList = flow("Price list", new Keyword("price list", Match.EXACT));
        assertThat(TriggerMatcher.match("price list", List.of(prices, priceList))).contains(priceList);
    }

    @Test
    void givesATieToTheFirstFlow() {
        PublishedFlow orders = flow("Orders", new Keyword("order", Match.CONTAINS));
        PublishedFlow tracking = flow("Tracking", new Keyword("status", Match.CONTAINS));
        assertThat(TriggerMatcher.match("order status", List.of(orders, tracking))).contains(orders);
    }

    @Test
    void neverMatchesABlankKeyword() {
        PublishedFlow welcome = flow("Welcome Bot", new Keyword("  ", Match.CONTAINS), new Keyword("hi", Match.EXACT));
        assertThat(TriggerMatcher.match("anything at all", List.of(welcome))).isEmpty();
    }

    @Test
    void matchesNothingWhenNoKeywordFits() {
        PublishedFlow welcome = flow("Welcome Bot", new Keyword("hi", Match.EXACT), new Keyword("menu", Match.CONTAINS));
        assertThat(TriggerMatcher.match("goodbye", List.of(welcome))).isEmpty();
    }

    @Test
    void matchesNothingWithoutText() {
        PublishedFlow welcome = flow("Welcome Bot", new Keyword("hi", Match.EXACT));
        assertThat(TriggerMatcher.match(null, List.of(welcome))).isEmpty();
    }

    private static PublishedFlow flow(String name, Keyword... keywords) {
        TriggerNode trigger = new TriggerNode("trigger", new Position(80, 160), List.of(keywords));
        return new PublishedFlow(UUID.randomUUID(), 1, name, new FlowDefinition(List.of(trigger), List.of()));
    }
}

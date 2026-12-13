package com.hatch.engine.run;

import com.hatch.engine.flow.PublishedFlow;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.TriggerNode;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

// Picks the flow a customer's message starts. Case and the spaces around the message don't count. A keyword that is the
// whole message beats one that is only part of it, whichever flow has it; between equals, the first flow in the list wins.
final class TriggerMatcher {

    private TriggerMatcher() {
    }

    static Optional<PublishedFlow> match(String text, List<PublishedFlow> flows) {
        if (text == null) return Optional.empty();
        String message = normalized(text);
        Optional<PublishedFlow> exact = firstStartedBy(message, Keyword.Match.EXACT, flows);
        if (exact.isPresent()) return exact;
        return firstStartedBy(message, Keyword.Match.CONTAINS, flows);
    }

    private static Optional<PublishedFlow> firstStartedBy(String message, Keyword.Match match, List<PublishedFlow> flows) {
        for (PublishedFlow flow : flows) {
            if (startsOn(message, match, flow.trigger())) return Optional.of(flow);
        }
        return Optional.empty();
    }

    // A blank keyword is skipped: as "part of the message" it would match everything
    private static boolean startsOn(String message, Keyword.Match match, TriggerNode trigger) {
        for (Keyword keyword : trigger.keywords()) {
            if (keyword.match() != match) continue;
            if (keyword.text() == null || keyword.text().isBlank()) continue;
            if (matches(message, normalized(keyword.text()), match)) return true;
        }
        return false;
    }

    private static boolean matches(String message, String keyword, Keyword.Match match) {
        return switch (match) {
            case EXACT -> message.equals(keyword);
            case CONTAINS -> message.contains(keyword);
        };
    }

    // The same rule platform-service uses to stop two live flows sharing a keyword. Condition compares text the same way.
    static String normalized(String text) {
        return text.strip().toLowerCase(Locale.ROOT);
    }
}

package com.hatch.engine.run;

import com.hatch.events.flow.ParseNode;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

// Runs a Parse node: looks for its kind of value in the source variable, keeps it and leaves by "found", or leaves by
// "notFound" with nothing changed. Sends nothing. The rules are on ParseNode, and the builder lists them for each kind (PARSE_KINDS in
// frontend/src/app/flows/step-choices.ts): change both together.
@Component
class ParseStep {

    static final String FOUND = "found";
    static final String NOT_FOUND = "notFound";

    // Thousands only count as such in groups of three ("1,200"); otherwise the comma ends the number ("4,5" is 4)
    private static final Pattern NUMBER = Pattern.compile("-?(?:\\d{1,3}(?:,\\d{3})+(?!\\d)|\\d+)(?:\\.\\d+)?");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}");
    private static final Pattern WORD = Pattern.compile("[a-z]+");
    private static final Set<String> YES_WORDS = Set.of("yes", "y", "yeah", "yep", "yup", "sure", "ok", "okay");
    private static final Set<String> NO_WORDS = Set.of("no", "n", "nope", "nah");
    // "not sure" isn't a yes
    private static final String NOT = "not";

    String run(ParseNode node, FlowRun run) {
        if (node.variable() == null || node.variable().isBlank()) throw new FlowRunFailedException("Parse " + node.id() + " has no name to keep what it finds under");
        String text = run.getVariables().getOrDefault(node.source(), "");
        Optional<String> found = find(node, text);
        if (found.isEmpty()) return NOT_FOUND;
        run.keep(node.variable(), found.get());
        return FOUND;
    }

    static Optional<String> find(ParseNode node, String text) {
        if (node.kind() == null) throw new FlowRunFailedException("Parse " + node.id() + " doesn't say what to look for");
        return switch (node.kind()) {
            case NUMBER -> firstMatch(NUMBER, text).map((number) -> number.replace(",", ""));
            case EMAIL -> firstMatch(EMAIL, text);
            case YES_NO -> yesOrNo(text);
        };
    }

    private static Optional<String> firstMatch(Pattern pattern, String text) {
        Matcher found = pattern.matcher(text);
        if (!found.find()) return Optional.empty();
        return Optional.of(found.group());
    }

    private static Optional<String> yesOrNo(String text) {
        Matcher words = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (words.find()) {
            if (words.group().equals(NOT)) return Optional.empty();
            if (YES_WORDS.contains(words.group())) return Optional.of("yes");
            if (NO_WORDS.contains(words.group())) return Optional.of("no");
        }
        return Optional.empty();
    }
}

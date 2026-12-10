package com.hatch.platform.flow;

import static org.assertj.core.api.Assertions.assertThat;

import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.Position;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.TriggerNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

// Plain unit tests: the checker is pure, so each rule gets its own small flow
class FlowCheckerTests {

    private static final Position HERE = new Position(0, 0);
    private static final Map<String, String> NOTHING_ELSE_LIVE = Map.of();

    @Test
    void passesATriggerJoinedToAMessage() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "Hi!")), List.of(line("trigger", "m1")));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesABotWithoutATrigger() {
        FlowDefinition flow = flow(List.of(message("m1", "Hi!")), List.of());
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem(null, "Your bot needs a trigger to start from."));
    }

    @Test
    void refusesATriggerWithOnlyBlankKeywords() {
        FlowDefinition flow = flow(List.of(trigger("  "), message("m1", "Hi!")), List.of(line("trigger", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("trigger", "Add a word that starts your bot."));
    }

    @Test
    void refusesATriggerWithNothingAfterIt() {
        FlowDefinition flow = flow(List.of(trigger("hi")), List.of());
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("trigger", "Connect a step after the trigger, so your bot has something to do."));
    }

    @Test
    void refusesAMessageWithoutText() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", " ")), List.of(line("trigger", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m1", "Type the message this step sends."));
    }

    @Test
    void refusesAMessageLongerThanWhatsAppAllows() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "a".repeat(4097))), List.of(line("trigger", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m1", "A message can be at most 4096 characters."));
    }

    @Test
    void refusesAStepThatNeverRuns() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "Hi!"), message("lost", "Bye!")), List.of(line("trigger", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("lost", "This step never runs: connect it or delete it."));
    }

    @Test
    void refusesALoop() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "Hi!"), message("m2", "Again!")), List.of(line("trigger", "m1"), line("m1", "m2"), line("m2", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m2", "This step leads back to an earlier one, so the bot would go round in circles."));
    }

    @Test
    void refusesAKeywordAnotherLiveBotStartsWith() {
        FlowDefinition flow = flow(List.of(trigger(" HI "), message("m1", "Hi!")), List.of(line("trigger", "m1")));
        List<FlowProblem> problems = FlowChecker.check(flow, Map.of("hi", "Welcome Bot"));
        assertThat(problems).containsExactly(new FlowProblem("trigger", "'HI' already starts Welcome Bot."));
    }

    @Test
    void refusesALineIntoTheTrigger() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "Hi!")), List.of(line("trigger", "m1"), line("m1", "trigger")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m1", "A line from this step goes into the trigger. The trigger only starts the bot."));
    }

    @Test
    void refusesTwoLinesFromOneOutput() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "Hi!"), message("m2", "Hello!")), List.of(line("trigger", "m1"), line("trigger", "m2")));
        assertThat(problemsIn(flow)).contains(new FlowProblem("trigger", "This step has two lines from one output. Keep one."));
    }

    @Test
    void refusesALineFromAnOutputTheStepDoesNotHave() {
        FlowEdge fromYes = new FlowEdge("e1", "trigger", "yes", "m1");
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "Hi!")), List.of(fromYes));
        assertThat(problemsIn(flow)).contains(new FlowProblem("trigger", "A line leaves this step from an output it doesn't have. Delete the line."));
    }

    @Test
    void refusesALineToAStepThatIsGone() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "Hi!")), List.of(line("trigger", "m1"), line("m1", "gone")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m1", "A line from this step goes to a step that isn't there any more. Delete the line."));
    }

    private static List<FlowProblem> problemsIn(FlowDefinition flow) {
        return FlowChecker.check(flow, NOTHING_ELSE_LIVE);
    }

    private static FlowDefinition flow(List<FlowNode> nodes, List<FlowEdge> edges) {
        return new FlowDefinition(nodes, edges);
    }

    private static TriggerNode trigger(String keyword) {
        return new TriggerNode("trigger", HERE, List.of(new Keyword(keyword, Keyword.Match.EXACT)));
    }

    private static SendMessageNode message(String id, String text) {
        return new SendMessageNode(id, HERE, text);
    }

    private static FlowEdge line(String from, String to) {
        return new FlowEdge(from + "-" + to, from, "next", to);
    }
}

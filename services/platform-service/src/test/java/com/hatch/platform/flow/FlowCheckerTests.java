package com.hatch.platform.flow;

import static org.assertj.core.api.Assertions.assertThat;

import com.hatch.events.flow.AskQuestionNode;
import com.hatch.events.flow.ConditionNode;
import com.hatch.events.flow.ConditionNode.Operator;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.Position;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.SetVariableNode;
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
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m2", "This step leads back to an earlier one without waiting for the customer, so the bot would go round in circles."));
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

    @Test
    void passesAQuestionWhoseAnswerALaterMessageUses() {
        FlowDefinition flow = flow(List.of(trigger("hi"), question("q1", "What's your name?", "name"), message("m1", "Nice to meet you, {{vars.name}}!")), List.of(line("trigger", "q1"), line("q1", "m1")));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesAQuestionWithoutText() {
        FlowDefinition flow = flow(List.of(trigger("hi"), question("q1", "", "name")), List.of(line("trigger", "q1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("q1", "Type the question this step asks."));
    }

    @Test
    void refusesAQuestionThatDoesNotNameItsAnswer() {
        FlowDefinition flow = flow(List.of(trigger("hi"), question("q1", "What's your name?", " ")), List.of(line("trigger", "q1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("q1", "Name the answer, so later steps can use it."));
    }

    @Test
    void refusesAnAnswerNameWithASpace() {
        FlowDefinition flow = flow(List.of(trigger("hi"), question("q1", "How many?", "table size")), List.of(line("trigger", "q1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("q1", "An answer's name uses only letters, digits and _, starts with a letter, and is at most 40 characters."));
    }

    @Test
    void refusesAValueNoStepKeeps() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "A table for {{vars.guests}}, {{vars.guests}}!")), List.of(line("trigger", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m1", "No step keeps a value called guests."));
    }

    @Test
    void passesALoopThroughAQuestion() {
        FlowDefinition flow = flow(List.of(trigger("hi"), question("q1", "Menu?", "choice"), message("m1", "Sorry, try again.")), List.of(line("trigger", "q1"), line("q1", "m1"), line("m1", "q1")));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesALoopAfterAQuestionThatNeverComesBackToIt() {
        FlowDefinition flow = flow(List.of(trigger("hi"), question("q1", "Menu?", "choice"), message("m1", "One"), message("m2", "Two")), List.of(line("trigger", "q1"), line("q1", "m1"), line("m1", "m2"), line("m2", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m2", "This step leads back to an earlier one without waiting for the customer, so the bot would go round in circles."));
    }

    @Test
    void passesAConditionOnAKeptAnswerWithBothWaysOut() {
        FlowDefinition flow = menuBot(condition("c1", "choice", Operator.IS, "yes"));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesAConditionWithoutAnAnswerToCheck() {
        FlowDefinition flow = menuBot(condition("c1", "", Operator.IS, "yes"));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("c1", "Pick the answer this step checks."));
    }

    @Test
    void refusesAConditionOnAValueNoStepKeeps() {
        FlowDefinition flow = menuBot(condition("c1", "guests", Operator.IS, "yes"));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("c1", "No step keeps a value called guests."));
    }

    @Test
    void refusesAConditionWithoutAComparison() {
        FlowDefinition flow = menuBot(condition("c1", "choice", null, "yes"));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("c1", "Choose how this step compares the answer."));
    }

    @Test
    void refusesAConditionWithNothingToCompareWith() {
        FlowDefinition flow = menuBot(condition("c1", "choice", Operator.CONTAINS, " "));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("c1", "Type what the answer is compared with."));
    }

    @Test
    void refusesANumberComparisonWithSomethingElse() {
        FlowDefinition flow = menuBot(condition("c1", "choice", Operator.GREATER_THAN, "eight"));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("c1", "Type a number to compare the answer with, like 8 or 2.5."));
    }

    @Test
    void passesANumberComparisonWithADecimal() {
        FlowDefinition flow = menuBot(condition("c1", "choice", Operator.LESS_THAN, " 2.5 "));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void passesAnEmptinessCheckWithoutAValue() {
        FlowDefinition flow = menuBot(condition("c1", "choice", Operator.IS_EMPTY, null));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void passesALoopBackToTheQuestionFromAConditionsNo() {
        List<FlowNode> nodes = List.of(trigger("hi"), question("q1", "Menu?", "choice"), condition("c1", "choice", Operator.IS, "yes"), message("m1", "Here it is."));
        FlowDefinition flow = flow(nodes, List.of(line("trigger", "q1"), line("q1", "c1"), line("c1", "yes", "m1"), line("c1", "no", "q1")));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesALoopThroughAConditionThatNeverWaits() {
        List<FlowNode> nodes = List.of(trigger("hi"), question("q1", "Menu?", "choice"), condition("c1", "choice", Operator.IS, "yes"), message("m1", "Try again."));
        FlowDefinition flow = flow(nodes, List.of(line("trigger", "q1"), line("q1", "c1"), line("c1", "no", "m1"), line("m1", "c1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m1", "This step leads back to an earlier one without waiting for the customer, so the bot would go round in circles."));
    }

    @Test
    void refusesALineFromAConditionsNextOutput() {
        FlowDefinition flow = flow(List.of(trigger("hi"), question("q1", "Menu?", "choice"), condition("c1", "choice", Operator.IS, "yes"), message("m1", "Hi")), List.of(line("trigger", "q1"), line("q1", "c1"), line("c1", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("c1", "A line leaves this step from an output it doesn't have. Delete the line."), new FlowProblem("m1", "This step never runs: connect it or delete it."));
    }

    // trigger → "Menu?" kept as choice → the condition → yes: the menu, no: "OK!"
    @Test
    void passesASetVariableThatALaterMessageUses() {
        assertThat(problemsIn(greetingBot(set("s1", "greeting", "Hello {{contact.name}}")))).isEmpty();
    }

    @Test
    void refusesASetVariableWithoutAName() {
        assertThat(problemsIn(greetingBot(set("s1", " ", "Hello")))).contains(new FlowProblem("s1", "Name the value, so later steps can use it."));
    }

    @Test
    void refusesAValueNameWithASpace() {
        assertThat(problemsIn(greetingBot(set("s1", "the greeting", "Hello")))).contains(new FlowProblem("s1", "A value's name uses only letters, digits and _, starts with a letter, and is at most 40 characters."));
    }

    @Test
    void refusesASetVariableWithoutAValue() {
        assertThat(problemsIn(greetingBot(set("s1", "greeting", "  ")))).containsExactly(new FlowProblem("s1", "Type the value this step keeps."));
    }

    @Test
    void refusesAValueLongerThanTheEngineKeeps() {
        assertThat(problemsIn(greetingBot(set("s1", "greeting", "a".repeat(1001))))).containsExactly(new FlowProblem("s1", "A value can be at most 1000 characters."));
    }

    @Test
    void refusesASetVariableUsingAValueNoStepKeeps() {
        assertThat(problemsIn(greetingBot(set("s1", "greeting", "Hello {{vars.name}}")))).containsExactly(new FlowProblem("s1", "No step keeps a value called name."));
    }

    @Test
    void passesAConditionOnASetValue() {
        FlowDefinition flow = flow(List.of(trigger("hi"), set("s1", "plan", "gold"), condition("c1", "plan", Operator.IS, "gold"), message("m1", "Welcome back!")), List.of(line("trigger", "s1"), line("s1", "c1"), line("c1", "yes", "m1")));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesALoopThroughASetVariable() {
        FlowDefinition flow = flow(List.of(trigger("hi"), set("s1", "plan", "gold"), message("m1", "Hi!")), List.of(line("trigger", "s1"), line("s1", "m1"), line("m1", "s1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m1", "This step leads back to an earlier one without waiting for the customer, so the bot would go round in circles."));
    }

    // "hi" → the Set variable → "{{vars.greeting}}!"
    private static FlowDefinition greetingBot(SetVariableNode set) {
        return flow(List.of(trigger("hi"), set, message("m1", "{{vars.greeting}}!")), List.of(line("trigger", set.id()), line(set.id(), "m1")));
    }

    private static SetVariableNode set(String id, String variable, String value) {
        return new SetVariableNode(id, HERE, variable, value);
    }

    private static FlowDefinition menuBot(ConditionNode condition) {
        List<FlowNode> nodes = List.of(trigger("hi"), question("q1", "Would you like the menu?", "choice"), condition, message("yes", "Here's the menu."), message("no", "OK!"));
        return flow(nodes, List.of(line("trigger", "q1"), line("q1", condition.id()), line(condition.id(), "yes", "yes"), line(condition.id(), "no", "no")));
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

    private static AskQuestionNode question(String id, String text, String variable) {
        return new AskQuestionNode(id, HERE, text, variable);
    }

    private static ConditionNode condition(String id, String variable, Operator operator, String value) {
        return new ConditionNode(id, HERE, variable, operator, value);
    }

    private static FlowEdge line(String from, String to) {
        return line(from, "next", to);
    }

    private static FlowEdge line(String from, String port, String to) {
        return new FlowEdge(from + "-" + port + "-" + to, from, port, to);
    }
}

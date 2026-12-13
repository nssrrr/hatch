package com.hatch.platform.flow;

import static org.assertj.core.api.Assertions.assertThat;

import com.hatch.events.flow.AskQuestionNode;
import com.hatch.events.flow.ButtonsNode;
import com.hatch.events.flow.Choice;
import com.hatch.events.flow.ListNode;
import com.hatch.events.flow.ConditionNode;
import com.hatch.events.flow.ConditionNode.Operator;
import com.hatch.events.flow.FlowDefinition;
import com.hatch.events.flow.FlowEdge;
import com.hatch.events.flow.FlowNode;
import com.hatch.events.flow.DelayNode;
import com.hatch.events.flow.WebhookNode;
import com.hatch.events.flow.WebhookNode.Save;
import com.hatch.events.flow.HandOverNode;
import com.hatch.events.flow.Keyword;
import com.hatch.events.flow.ParseNode;
import com.hatch.events.flow.ParseNode.Kind;
import com.hatch.events.flow.Position;
import com.hatch.events.flow.SendMessageNode;
import com.hatch.events.flow.SendTemplateNode;
import com.hatch.events.flow.SetVariableNode;
import com.hatch.events.flow.TriggerNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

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
    void passesAHandOverWithANoteForTheTeam() {
        assertThat(problemsIn(helpBot(new HandOverNode("h1", HERE, "Wants to talk to {{contact.name}}'s order")))).isEmpty();
    }

    @Test
    void refusesANoteForTheTeamOver500Characters() {
        assertThat(problemsIn(helpBot(new HandOverNode("h1", HERE, "a".repeat(501))))).containsExactly(new FlowProblem("h1", "A note for your team can be at most 500 characters."));
    }

    @Test
    void refusesALineAfterAHandOver() {
        FlowDefinition flow = flow(List.of(trigger("help"), new HandOverNode("h1", HERE, ""), message("m1", "Still here?")), List.of(line("trigger", "h1"), line("h1", "m1")));
        assertThat(problemsIn(flow)).contains(new FlowProblem("h1", "A line leaves this step from an output it doesn't have. Delete the line."));
    }

    // Bread Bot on staging (011 slice 3): {{bread}} went out as typed
    @Test
    void refusesAKeptValueWrittenWithoutVars() {
        FlowDefinition flow = flow(List.of(trigger("hi"), question("q1", "Which bread?", "bread"), message("m1", "{{bread}} it is, {{contact.name}}.")), List.of(line("trigger", "q1"), line("q1", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m1", "{{bread}} would go out as typed. To use the kept value, write {{vars.bread}}."));
    }

    @Test
    void refusesAPlaceholderHatchCannotFillIn() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "Hi {{contact.email}}, call {{contact.phone}}.")), List.of(line("trigger", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m1", "{{contact.email}} would go out as typed. Hatch fills in {{contact.name}}, {{contact.phone}} and {{vars.<name>}}; use the buttons under the message."));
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

    @Test
    void passesADelayOfAMinute() {
        assertThat(problemsIn(remindBot(new DelayNode("d1", HERE, 1, DelayNode.Unit.MINUTES)))).isEmpty();
    }

    @Test
    void passesADelayOfADay() {
        assertThat(problemsIn(remindBot(new DelayNode("d1", HERE, 24, DelayNode.Unit.HOURS)))).isEmpty();
    }

    @Test
    void refusesADelayOfNothing() {
        assertThat(problemsIn(remindBot(new DelayNode("d1", HERE, 0, DelayNode.Unit.MINUTES)))).containsExactly(new FlowProblem("d1", "A delay can be from 1 minute to 24 hours."));
    }

    @Test
    void refusesADelayOfMoreThanADay() {
        assertThat(problemsIn(remindBot(new DelayNode("d1", HERE, 1441, DelayNode.Unit.MINUTES)))).containsExactly(new FlowProblem("d1", "A delay can be from 1 minute to 24 hours."));
    }

    // A Delay doesn't wait for the customer: the bot would message them every few minutes for ever
    @Test
    void refusesALoopThroughOnlyADelay() {
        FlowDefinition flow = flow(List.of(trigger("hi"), message("m1", "Still there?"), new DelayNode("d1", HERE, 5, DelayNode.Unit.MINUTES)), List.of(line("trigger", "m1"), line("m1", "d1"), line("d1", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("d1", "This step leads back to an earlier one without waiting for the customer, so the bot would go round in circles."));
    }

    @Test
    void passesAWebhookWithAnHttpsAddressAndBothWaysOut() {
        assertThat(problemsIn(orderBot(new WebhookNode("w1", HERE, "https://example.com/orders?source=hatch", List.of())))).isEmpty();
    }

    @Test
    void refusesAWebhookWithoutAnAddress() {
        assertThat(problemsIn(orderBot(new WebhookNode("w1", HERE, " ", List.of())))).containsExactly(new FlowProblem("w1", "Paste the address of your system, like https://example.com/orders."));
    }

    @Test
    void refusesAWebhookOverPlainHttp() {
        assertThat(problemsIn(orderBot(new WebhookNode("w1", HERE, "http://example.com/orders", List.of())))).containsExactly(new FlowProblem("w1", "Hatch only calls https:// addresses, so what it sends stays private."));
    }

    @Test
    void refusesAWebhookAddressThatIsntAWebAddress() {
        assertThat(problemsIn(orderBot(new WebhookNode("w1", HERE, "example.com/orders", List.of())))).containsExactly(new FlowProblem("w1", "That isn't a full web address. It looks like https://example.com/orders."));
    }

    @Test
    void refusesAWebhookAddressWithASignInInIt() {
        assertThat(problemsIn(orderBot(new WebhookNode("w1", HERE, "https://sam:secret@example.com/orders", List.of())))).containsExactly(new FlowProblem("w1", "That isn't a full web address. It looks like https://example.com/orders."));
    }

    @Test
    void refusesAWebhookAddressThatIsTooLong() {
        String url = "https://example.com/" + "a".repeat(FlowChecker.MAX_URL_LENGTH);
        assertThat(problemsIn(orderBot(new WebhookNode("w1", HERE, url, List.of())))).containsExactly(new FlowProblem("w1", "An address can be at most " + FlowChecker.MAX_URL_LENGTH + " characters."));
    }

    @Test
    void refusesALineFromAWebhookOutputItDoesntHave() {
        WebhookNode webhook = new WebhookNode("w1", HERE, "https://example.com/orders", List.of());
        FlowDefinition flow = flow(List.of(trigger("order"), webhook, message("m1", "Got it.")), List.of(line("trigger", "w1"), line("w1", "m1")));
        assertThat(problemsIn(flow)).isNotEmpty();
    }

    @Test
    void passesAWebhookThatSavesFromItsAnswerForALaterMessage() {
        WebhookNode webhook = new WebhookNode("w1", HERE, "https://example.com/orders", List.of(new Save("order.status", "status"), new Save("items.0.name", "first")));
        FlowDefinition flow = flow(List.of(trigger("order"), webhook, message("m1", "Your order is {{vars.status}}, starting with {{vars.first}}.")), List.of(line("trigger", "w1"), line("w1", WebhookNode.WORKED, "m1")));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesASaveWithoutAPlaceInTheAnswer() {
        assertThat(problemsIn(orderBot(webhookSaving(new Save(" ", "status"))))).containsExactly(new FlowProblem("w1", "Say where the value is in the answer, like order.status or items.0.name."));
    }

    @ParameterizedTest
    @ValueSource(strings = { "order status", "order..status", ".status", "order." })
    void refusesASavePathWithASpaceOrAnEmptyStep(String path) {
        assertThat(problemsIn(orderBot(webhookSaving(new Save(path, "status"))))).containsExactly(new FlowProblem("w1", "Say where the value is in the answer, like order.status or items.0.name."));
    }

    @Test
    void refusesASaveWithoutAName() {
        assertThat(problemsIn(orderBot(webhookSaving(new Save("order.status", ""))))).containsExactly(new FlowProblem("w1", "Name each value you save from the answer."));
    }

    @Test
    void refusesMoreSavesThanAWebhookCanKeep() {
        Save[] saves = new Save[FlowChecker.MAX_SAVES + 1];
        for (int i = 0; i < saves.length; i++) saves[i] = new Save("values." + i, "value" + i);
        assertThat(problemsIn(orderBot(webhookSaving(saves)))).containsExactly(new FlowProblem("w1", "A webhook can save at most " + FlowChecker.MAX_SAVES + " values from its answer."));
    }

    // A Webhook doesn't wait for the customer: the bot would call the business over and over
    @Test
    void refusesALoopThroughOnlyAWebhook() {
        WebhookNode webhook = new WebhookNode("w1", HERE, "https://example.com/orders", List.of());
        FlowDefinition flow = flow(List.of(trigger("order"), message("m1", "Trying again."), webhook), List.of(line("trigger", "m1"), line("m1", "w1"), line("w1", WebhookNode.DIDNT_WORK, "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("w1", "This step leads back to an earlier one without waiting for the customer, so the bot would go round in circles."));
    }

    @Test
    void passesAParseOnAKeptAnswerWithBothWaysOut() {
        assertThat(problemsIn(tableBot(parse("p1", "guests", Kind.NUMBER, "guests")))).isEmpty();
    }

    @Test
    void refusesAParseWithoutAnAnswerToRead() {
        assertThat(problemsIn(tableBot(parse("p1", " ", Kind.NUMBER, "guests")))).containsExactly(new FlowProblem("p1", "Pick the answer this step reads."));
    }

    @Test
    void refusesAParseOfAValueNoStepKeeps() {
        assertThat(problemsIn(tableBot(parse("p1", "people", Kind.NUMBER, "guests")))).containsExactly(new FlowProblem("p1", "No step keeps a value called people."));
    }

    @Test
    void refusesAParseThatDoesNotSayWhatToLookFor() {
        assertThat(problemsIn(tableBot(parse("p1", "guests", null, "guests")))).containsExactly(new FlowProblem("p1", "Choose what this step looks for."));
    }

    @Test
    void refusesAParseThatDoesNotNameWhatItFinds() {
        assertThat(problemsIn(tableBot(parse("p1", "guests", Kind.NUMBER, "")))).containsExactly(new FlowProblem("p1", "Name what it finds, so later steps can use it."));
    }

    @Test
    void passesAConditionOnWhatAParseFinds() {
        FlowDefinition flow = flow(List.of(trigger("hi"), question("q1", "How many?", "guests"), parse("p1", "guests", Kind.NUMBER, "count"), condition("c1", "count", Operator.GREATER_THAN, "8"), message("m1", "Please call us.")), List.of(line("trigger", "q1"), line("q1", "p1"), line("p1", "found", "c1"), line("c1", "yes", "m1")));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesALineFromAParsesNextOutput() {
        FlowDefinition flow = flow(List.of(trigger("hi"), question("q1", "How many?", "guests"), parse("p1", "guests", Kind.NUMBER, "guests"), message("m1", "Thanks!")), List.of(line("trigger", "q1"), line("q1", "p1"), line("p1", "m1")));
        assertThat(problemsIn(flow)).contains(new FlowProblem("p1", "A line leaves this step from an output it doesn't have. Delete the line."));
    }

    // "help" → "Someone from our team…" → the Hand over
    private static FlowDefinition helpBot(HandOverNode handOver) {
        return flow(List.of(trigger("help"), message("m1", "Someone from our team will be with you shortly."), handOver), List.of(line("trigger", "m1"), line("m1", handOver.id())));
    }

    private static WebhookNode webhookSaving(Save... saves) {
        return new WebhookNode("w1", HERE, "https://example.com/orders", List.of(saves));
    }

    // "order" → the Webhook → "Got it." when it works, "Sorry." when it doesn't
    private static FlowDefinition orderBot(WebhookNode webhook) {
        List<FlowNode> nodes = List.of(trigger("order"), webhook, message("m1", "Got it."), message("m2", "Sorry."));
        return flow(nodes, List.of(line("trigger", webhook.id()), line(webhook.id(), WebhookNode.WORKED, "m1"), line(webhook.id(), WebhookNode.DIDNT_WORK, "m2")));
    }

    // "remind" → "We'll remind you" → the Delay → "Here's your reminder!"
    private static FlowDefinition remindBot(DelayNode delay) {
        List<FlowNode> nodes = List.of(trigger("remind"), message("m1", "We'll remind you in a minute."), delay, message("m2", "{{contact.name}}, here's your reminder!"));
        return flow(nodes, List.of(line("trigger", "m1"), line("m1", delay.id()), line(delay.id(), "m2")));
    }

    // "hi" → "How many of you?" → the Parse → found: "Great!" / not found: "Sorry…" and the question again
    private static FlowDefinition tableBot(ParseNode parse) {
        List<FlowNode> nodes = List.of(trigger("hi"), question("q1", "How many of you?", "guests"), parse, message("m1", "Great, a table for {{vars.guests}}!"), message("m2", "Sorry, I didn't catch a number."));
        return flow(nodes, List.of(line("trigger", "q1"), line("q1", parse.id()), line(parse.id(), "found", "m1"), line(parse.id(), "notFound", "m2"), line("m2", "q1")));
    }

    private static ParseNode parse(String id, String source, Kind kind, String variable) {
        return new ParseNode(id, HERE, source, kind, variable);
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

    @Test
    void passesATemplateWithEveryBlankFilledIn() {
        SendTemplateNode orderReady = template("t1", "Order {{1}}", "Hi {{1}}, your order {{2}} is ready", List.of("{{vars.order}}"), List.of("{{contact.name}}", "{{vars.order}}"));
        assertThat(problemsIn(templateBot(orderReady))).isEmpty();
    }

    @Test
    void refusesATemplateStepWithNoTemplatePicked() {
        SendTemplateNode nothing = new SendTemplateNode("t1", HERE, null, null, null, null, null, null, false, null, null);
        assertThat(problemsIn(templateBot(nothing))).containsExactly(new FlowProblem("t1", "Pick the template this step sends."));
    }

    @Test
    void refusesATemplateWithABlankLeftEmpty() {
        SendTemplateNode orderReady = template("t1", null, "Hi {{1}}, your order {{2}} is ready, {{1}}", List.of(), List.of("{{contact.name}}", " "));
        assertThat(problemsIn(templateBot(orderReady))).containsExactly(new FlowProblem("t1", "Fill in {{2}} in the template's message."));
    }

    @Test
    void refusesMoreValuesThanTheTemplateHasBlanks() {
        SendTemplateNode helloWorld = template("t1", "Hello World", "Welcome!", List.of("extra"), List.of());
        assertThat(problemsIn(templateBot(helloWorld))).containsExactly(new FlowProblem("t1", "This step fills in more blanks than the template's header has. Pick the template again."));
    }

    @Test
    void refusesATemplateValueUsingAnAnswerNoStepKeeps() {
        SendTemplateNode orderReady = template("t1", null, "Hi {{1}}", List.of(), List.of("{{vars.nickname}}"));
        assertThat(problemsIn(templateBot(orderReady))).containsExactly(new FlowProblem("t1", "No step keeps a value called nickname."));
    }

    @Test
    void passesButtonsWithAPathForEachAndOther() {
        FlowDefinition flow = flow(List.of(trigger("hi"), pickUpOrDelivery("how"), message("m1", "See you soon."), message("m2", "We'll bring it, {{vars.how}}."), message("m3", "Tap a button.")), List.of(line("trigger", "b1"), line("b1", "pickup", "m1"), line("b1", "delivery", "m2"), line("b1", "other", "m3"), line("m3", "b1")));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesALineFromAButtonTheStepDoesNotHave() {
        FlowDefinition flow = flow(List.of(trigger("hi"), pickUpOrDelivery(null), message("m1", "See you soon.")), List.of(line("trigger", "b1"), line("b1", "collect", "m1")));
        assertThat(problemsIn(flow)).contains(new FlowProblem("b1", "A line leaves this step from an output it doesn't have. Delete the line."));
    }

    @Test
    void refusesMoreThanThreeButtons() {
        List<Choice> four = List.of(new Choice("a", "One", null), new Choice("b", "Two", null), new Choice("c", "Three", null), new Choice("d", "Four", null));
        FlowDefinition flow = flow(List.of(trigger("hi"), new ButtonsNode("b1", HERE, "Pick one", four, null)), List.of(line("trigger", "b1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("b1", "A step can have at most 3 buttons."));
    }

    @Test
    void refusesAButtonTitleOver20Characters() {
        List<Choice> choices = List.of(new Choice("a", "Collect it from the shop", null));
        FlowDefinition flow = flow(List.of(trigger("hi"), new ButtonsNode("b1", HERE, "Pick one", choices, null)), List.of(line("trigger", "b1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("b1", "A button's title can be at most 20 characters."));
    }

    @Test
    void refusesTwoButtonsWithTheSameTitle() {
        List<Choice> choices = List.of(new Choice("a", "Yes", null), new Choice("b", "yes ", null));
        FlowDefinition flow = flow(List.of(trigger("hi"), new ButtonsNode("b1", HERE, "Sure?", choices, null)), List.of(line("trigger", "b1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("b1", "Two buttons are called “yes”. Give each its own title."));
    }

    @Test
    void refusesButtonsWithoutText() {
        FlowDefinition flow = flow(List.of(trigger("hi"), new ButtonsNode("b1", HERE, " ", List.of(new Choice("a", "Yes", null)), null)), List.of(line("trigger", "b1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("b1", "Type the message above the buttons."));
    }

    @Test
    void refusesALoopFromButtonsThatNeverComesBackToThem() {
        FlowDefinition flow = flow(List.of(trigger("hi"), pickUpOrDelivery(null), message("m1", "One"), message("m2", "Two")), List.of(line("trigger", "b1"), line("b1", "pickup", "m1"), line("m1", "m2"), line("m2", "m1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("m2", "This step leads back to an earlier one without waiting for the customer, so the bot would go round in circles."));
    }

    @Test
    void passesAListWithAPathForEachChoiceAndOther() {
        FlowDefinition flow = flow(List.of(trigger("hi"), breads("See the breads", List.of(new Choice("sourdough", "Sourdough", "Our house loaf"), new Choice("rye", "Rye", null))), message("m1", "Sourdough it is."), message("m2", "Rye it is.")), List.of(line("trigger", "l1"), line("l1", "sourdough", "m1"), line("l1", "rye", "m2")));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesMoreThanTenChoicesInAList() {
        List<Choice> eleven = new ArrayList<>();
        for (int n = 1; n <= 11; n++) eleven.add(new Choice("c" + n, "Bread " + n, null));
        assertThat(problemsIn(flow(List.of(trigger("hi"), breads("See the breads", eleven)), List.of(line("trigger", "l1"))))).containsExactly(new FlowProblem("l1", "A list can have at most 10 choices."));
    }

    @Test
    void refusesAListChoiceTitleOver24Characters() {
        List<Choice> choices = List.of(new Choice("a", "Sourdough with sunflower seeds", null));
        assertThat(problemsIn(flow(List.of(trigger("hi"), breads("See the breads", choices)), List.of(line("trigger", "l1"))))).containsExactly(new FlowProblem("l1", "A choice's title can be at most 24 characters."));
    }

    @Test
    void refusesAListChoiceDescriptionOver72Characters() {
        List<Choice> choices = List.of(new Choice("a", "Sourdough", "Slow-proved for two days, baked in our stone oven every morning before six"));
        assertThat(problemsIn(flow(List.of(trigger("hi"), breads("See the breads", choices)), List.of(line("trigger", "l1"))))).containsExactly(new FlowProblem("l1", "A choice's description can be at most 72 characters."));
    }

    @Test
    void refusesAListWithoutTheButtonThatOpensIt() {
        List<Choice> choices = List.of(new Choice("a", "Sourdough", null));
        assertThat(problemsIn(flow(List.of(trigger("hi"), breads(" ", choices)), List.of(line("trigger", "l1"))))).containsExactly(new FlowProblem("l1", "Name the button that opens the list."));
    }

    @Test
    void passesATemplateThatWaitsWithAPathForEachQuickReplyAndOther() {
        FlowDefinition flow = flow(List.of(trigger("hi"), waitingTemplate(List.of("On my way", "Need more time")), message("m1", "See you soon!"), message("m2", "No rush.")), List.of(line("trigger", "t1"), line("t1", "On my way", "m1"), line("t1", "Need more time", "m2")));
        assertThat(problemsIn(flow)).isEmpty();
    }

    @Test
    void refusesToWaitForATapOnATemplateWithoutQuickReplies() {
        FlowDefinition flow = flow(List.of(trigger("hi"), waitingTemplate(List.of())), List.of(line("trigger", "t1")));
        assertThat(problemsIn(flow)).containsExactly(new FlowProblem("t1", "This template has no quick replies to wait for. Turn off “Wait for a tap”, or pick another template."));
    }

    @Test
    void refusesALineFromNextOnceTheTemplateWaitsForATap() {
        FlowDefinition flow = flow(List.of(trigger("hi"), waitingTemplate(List.of("On my way")), message("m1", "See you soon!")), List.of(line("trigger", "t1"), line("t1", "next", "m1")));
        assertThat(problemsIn(flow)).contains(new FlowProblem("t1", "A line leaves this step from an output it doesn't have. Delete the line."));
    }

    // order_ready, filled in, waiting for a tap on one of quickReplies
    private static SendTemplateNode waitingTemplate(List<String> quickReplies) {
        return new SendTemplateNode("t1", HERE, "order_ready", "en_US", null, "Hi {{1}}, your order is ready.", List.of(), List.of("{{contact.name}}"), true, quickReplies, "reply");
    }

    private static ListNode breads(String buttonLabel, List<Choice> choices) {
        return new ListNode("l1", HERE, "Which bread?", buttonLabel, choices, null);
    }

    private static ButtonsNode pickUpOrDelivery(String variable) {
        return new ButtonsNode("b1", HERE, "Pick up or delivery?", List.of(new Choice("pickup", "Pick up", null), new Choice("delivery", "Delivery", null)), variable);
    }

    // Asks for the order number, then sends the template
    private static FlowDefinition templateBot(SendTemplateNode template) {
        return flow(List.of(trigger("ready"), question("q1", "What's your order number?", "order"), template), List.of(line("trigger", "q1"), line("q1", template.id())));
    }

    private static SendTemplateNode template(String id, String header, String body, List<String> headerValues, List<String> bodyValues) {
        return new SendTemplateNode(id, HERE, "order_ready", "en_US", header, body, headerValues, bodyValues, false, List.of(), null);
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

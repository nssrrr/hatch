package com.hatch.engine.run;

import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.events.flow.Choice;
import com.hatch.events.flow.SendTemplateNode;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

// Runs a Send template node: each value is filled in like a message's text, and the template goes out through the
// connector, which checks it's still approved and fits. The chat shows its body with the values in. With waitForTap the
// run then waits for a tap on one of its quick replies.
@Component
class SendTemplateStep {

    private static final Pattern TEMPLATE_VARIABLE = Pattern.compile("\\{\\{(\\d+)}}");
    // Meta refuses a value with a line break, a tab or more than four spaces in a row (#132018), and an answer can have them
    private static final Pattern SPACES = Pattern.compile("\\s+");

    private final OutgoingMessages outgoing;

    SendTemplateStep(OutgoingMessages outgoing) {
        this.outgoing = outgoing;
    }

    String run(SendTemplateNode node, FlowRun run, MessageReceived received, int stepNumber) {
        List<String> headerValues = filledIn(node, node.headerValues(), "header", run, received);
        List<String> bodyValues = filledIn(node, node.bodyValues(), "message", run, received);
        MessageSend.Template template = new MessageSend.Template(node.templateName(), node.language(), headerValues, bodyValues);
        outgoing.sendTemplate(received, node.id(), stepNumber, bodyText(node.body(), bodyValues), template);
        if (node.waitForTap()) run.waitFor(node.id());
        return FlowRunner.NEXT;
    }

    // A tapped quick reply comes back as a "button" message with the button's text as its choice; anything else leaves by other
    static String exitFor(SendTemplateNode node, MessageReceived answer) {
        boolean tapped = "button".equals(answer.type()) && node.quickReplies().contains(answer.choiceId());
        return tapped ? answer.choiceId() : Choice.OTHER;
    }

    // A value that comes out empty fails the run here, rather than sending something Meta refuses
    private static List<String> filledIn(SendTemplateNode node, List<String> values, String part, FlowRun run, MessageReceived received) {
        List<String> filled = new ArrayList<>();
        for (String value : values) {
            String text = MessageText.render(value, received.contactName(), received.contactWaId(), run.getVariables());
            String oneLine = SPACES.matcher(text).replaceAll(" ").strip();
            if (oneLine.isEmpty()) throw new FlowRunFailedException("{{" + (filled.size() + 1) + "}} in the " + part + " of template " + node.templateName() + " came out empty in step " + node.id());
            filled.add(oneLine);
        }
        return filled;
    }

    private static String bodyText(String body, List<String> values) {
        return TEMPLATE_VARIABLE.matcher(body).replaceAll((found) -> Matcher.quoteReplacement(valueAt(values, Integer.parseInt(found.group(1)))));
    }

    private static String valueAt(List<String> values, int number) {
        if (number < 1 || number > values.size()) return "{{" + number + "}}";
        return values.get(number - 1);
    }
}

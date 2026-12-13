package com.hatch.engine.run;

import com.hatch.events.MessageReceived;
import com.hatch.events.MessageSend;
import com.hatch.events.flow.ButtonsNode;
import com.hatch.events.flow.Choice;
import com.hatch.events.flow.ListNode;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

// Runs the steps that offer choices, Buttons and List: sends the text with the choices under it (reply buttons, or a
// menu behind a button), then the run waits, as on an Ask question. Each choice's ID is "<step id>:<choice id>", so a tap
// on another step's choices never matches this one's.
@Component
class ChoicesStep {

    private final OutgoingMessages outgoing;

    ChoicesStep(OutgoingMessages outgoing) {
        this.outgoing = outgoing;
    }

    String runButtons(ButtonsNode node, FlowRun run, MessageReceived received, int stepNumber) {
        MessageSend.Interactive buttons = new MessageSend.Interactive("buttons", null, choicesOf(node.id(), node.choices()));
        return send(node.id(), node.text(), buttons, run, received, stepNumber);
    }

    String runList(ListNode node, FlowRun run, MessageReceived received, int stepNumber) {
        MessageSend.Interactive list = new MessageSend.Interactive("list", node.buttonLabel(), choicesOf(node.id(), node.choices()));
        return send(node.id(), node.text(), list, run, received, stepNumber);
    }

    // The output the customer's answer leaves by: the picked choice's, or other for anything else
    static String exitFor(String nodeId, List<Choice> choices, MessageReceived answer) {
        for (Choice choice : choices) {
            if (choiceIdOf(nodeId, choice).equals(answer.choiceId())) return choice.id();
        }
        return Choice.OTHER;
    }

    private String send(String nodeId, String text, MessageSend.Interactive interactive, FlowRun run, MessageReceived received, int stepNumber) {
        String rendered = MessageText.render(text, received.contactName(), received.contactWaId(), run.getVariables());
        outgoing.sendInteractive(received, nodeId, stepNumber, rendered, interactive);
        run.waitFor(nodeId);
        return FlowRunner.NEXT;
    }

    private static List<MessageSend.Interactive.Choice> choicesOf(String nodeId, List<Choice> choices) {
        List<MessageSend.Interactive.Choice> sent = new ArrayList<>();
        for (Choice choice : choices) sent.add(new MessageSend.Interactive.Choice(choiceIdOf(nodeId, choice), choice.title(), choice.description()));
        return sent;
    }

    private static String choiceIdOf(String nodeId, Choice choice) {
        return nodeId + ":" + choice.id();
    }
}

package com.hatch.engine.run;

import com.hatch.events.MessageReceived;
import com.hatch.events.flow.AskQuestionNode;
import org.springframework.stereotype.Component;

// Runs an Ask question node: sends the question like a Send message, then the run waits. FlowRunner stops walking once
// the run waits, and carries on from the question's output when the customer answers.
@Component
class AskQuestionStep {

    private final OutgoingMessages outgoing;

    AskQuestionStep(OutgoingMessages outgoing) {
        this.outgoing = outgoing;
    }

    // Returns the output the run leaves by once the customer has answered
    String run(AskQuestionNode node, FlowRun run, MessageReceived received, int stepNumber) {
        String text = MessageText.render(node.text(), received.contactName(), received.contactWaId(), run.getVariables());
        outgoing.send(received, node.id(), stepNumber, text);
        run.waitFor(node.id());
        return FlowRunner.NEXT;
    }
}

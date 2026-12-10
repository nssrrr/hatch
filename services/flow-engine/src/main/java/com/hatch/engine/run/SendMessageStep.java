package com.hatch.engine.run;

import com.hatch.events.MessageReceived;
import com.hatch.events.flow.SendMessageNode;
import org.springframework.stereotype.Component;

// Runs a Send message node: its text, with the contact's details and the run's answers filled in, goes to the customer
@Component
class SendMessageStep {

    private final OutgoingMessages outgoing;

    SendMessageStep(OutgoingMessages outgoing) {
        this.outgoing = outgoing;
    }

    // Returns the output the run leaves by
    String run(SendMessageNode node, FlowRun run, MessageReceived received, int stepNumber) {
        String text = MessageText.render(node.text(), received.contactName(), received.contactWaId(), run.getVariables());
        outgoing.send(received, node.id(), stepNumber, text);
        return FlowRunner.NEXT;
    }
}

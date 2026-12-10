package com.hatch.engine.run;

import com.hatch.events.MessageReceived;
import com.hatch.events.flow.SetVariableNode;
import org.springframework.stereotype.Component;

// Runs a Set variable node: fills in its value like a message's text, then keeps it on the run. Sends nothing.
@Component
class SetVariableStep {

    // Returns the output the run leaves by
    String run(SetVariableNode node, FlowRun run, MessageReceived received) {
        if (node.variable() == null || node.variable().isBlank()) throw new FlowRunFailedException("Set variable " + node.id() + " has no name to keep its value under");
        String template = node.value() == null ? "" : node.value();
        String value = MessageText.render(template, received.contactName(), received.contactWaId(), run.getVariables());
        run.keep(node.variable(), value);
        return FlowRunner.NEXT;
    }
}

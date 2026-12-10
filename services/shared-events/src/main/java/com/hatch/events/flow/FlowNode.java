package com.hatch.events.flow;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

// One step of a flow. In JSON, "type" says which kind it is. A new kind of step is a new record here: the engine switches
// over this sealed type, so it won't compile until it knows how to run the new step.
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({ @JsonSubTypes.Type(value = TriggerNode.class, name = "trigger"), @JsonSubTypes.Type(value = SendMessageNode.class, name = "sendMessage"), @JsonSubTypes.Type(value = AskQuestionNode.class, name = "askQuestion"), @JsonSubTypes.Type(value = ConditionNode.class, name = "condition"), @JsonSubTypes.Type(value = SetVariableNode.class, name = "setVariable") })
public sealed interface FlowNode permits TriggerNode, SendMessageNode, AskQuestionNode, ConditionNode, SetVariableNode {

    String id();

    Position position();
}

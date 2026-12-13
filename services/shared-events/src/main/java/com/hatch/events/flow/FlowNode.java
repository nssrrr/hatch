package com.hatch.events.flow;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

// One step of a flow. In JSON, "type" says which kind it is. A new kind of step is a new record here: the engine switches
// over this sealed type, so it won't compile until it knows how to run the new step.
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
@JsonSubTypes({ @JsonSubTypes.Type(value = TriggerNode.class, name = "trigger"), @JsonSubTypes.Type(value = SendMessageNode.class, name = "sendMessage"), @JsonSubTypes.Type(value = SendTemplateNode.class, name = "sendTemplate"), @JsonSubTypes.Type(value = AskQuestionNode.class, name = "askQuestion"), @JsonSubTypes.Type(value = ButtonsNode.class, name = "buttons"), @JsonSubTypes.Type(value = ListNode.class, name = "list"), @JsonSubTypes.Type(value = ConditionNode.class, name = "condition"), @JsonSubTypes.Type(value = SetVariableNode.class, name = "setVariable"), @JsonSubTypes.Type(value = ParseNode.class, name = "parse"), @JsonSubTypes.Type(value = HandOverNode.class, name = "handOver"), @JsonSubTypes.Type(value = DelayNode.class, name = "delay"), @JsonSubTypes.Type(value = WebhookNode.class, name = "webhook") })
public sealed interface FlowNode permits TriggerNode, SendMessageNode, SendTemplateNode, AskQuestionNode, ButtonsNode, ListNode, ConditionNode, SetVariableNode, ParseNode, HandOverNode, DelayNode, WebhookNode {

    String id();

    Position position();
}

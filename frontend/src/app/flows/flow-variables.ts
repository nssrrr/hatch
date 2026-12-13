import { AskQuestionNode, ButtonsNode, FlowDefinition, FlowNode, ListNode, NodeType, ParseNode, SendTemplateNode, SetVariableNode, WebhookNode } from './flow.models';

// The values a flow keeps for later steps, {{vars.<name>}}: which names are valid and which steps set them.

// A name the flow keeps a value under, and the steps that set it, in the flow's order
export interface FlowVariable {
  name: string;
  setBy: KeepingStep[];
}

// The steps that keep a value under a name
export type KeepingStep = AskQuestionNode | ButtonsNode | ListNode | SendTemplateNode | SetVariableNode | ParseNode | WebhookNode;
const ONE_VALUE_TYPES = new Set<NodeType>(['askQuestion', 'buttons', 'list', 'setVariable', 'parse']);

// The names a step keeps values under: one for most, none for a Send template that doesn't wait for a tap, and one per
// save for a Webhook
function keptNames(node: FlowNode): string[] {
  if (node.type === 'webhook') return node.saves.map((save) => save.variable);
  if (node.type === 'sendTemplate') return node.waitForTap ? [node.variable] : [];
  if (!keepsOneValue(node)) return [];
  return [node.variable];
}

function keepsOneValue(node: FlowNode): node is AskQuestionNode | ButtonsNode | ListNode | SetVariableNode | ParseNode {
  return ONE_VALUE_TYPES.has(node.type);
}

// The same rule as platform-service's FlowChecker: what {{vars.<name>}} can hold
const VARIABLE_NAME = /^[A-Za-z][A-Za-z0-9_]{0,39}$/;

export function isVariableName(name: string): boolean {
  return VARIABLE_NAME.test(name);
}

// Every variable the flow's steps keep (questions' answers, tapped buttons, picked choices, tapped template replies, Set
// variables, Parses and what Webhooks save), sorted, each with the steps that set it, for the variables panel. A name that isn't valid yet is left out: it can't be used until it's fixed.
export function variablesOf(definition: FlowDefinition): FlowVariable[] {
  const setters = new Map<string, FlowVariable['setBy']>();
  const kept = definition.nodes.flatMap((node) => keptNames(node).map((name) => ({ name, node: node as KeepingStep })));
  for (const { name, node } of kept) {
    if (!isVariableName(name)) continue;
    setters.set(name, [...(setters.get(name) ?? []), node]);
  }
  const names = [...setters.keys()].sort();
  return names.map((name) => ({ name, setBy: setters.get(name)! }));
}

// Just the names, for the insert buttons and the lists in Condition and Parse
export function variableNames(definition: FlowDefinition): string[] {
  return variablesOf(definition).map((variable) => variable.name);
}

// The names to pick from in a list, plus the one already picked even when no step keeps it any more, so the choice
// doesn't silently change. Publish then says which step to fix.
export function namesWithCurrent(names: readonly string[], current: string): readonly string[] {
  if (current.length === 0 || names.includes(current)) return names;
  return [...names, current];
}

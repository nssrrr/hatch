// A flow definition as platform-service stores it and flow-engine runs it (com.hatch.events.flow on the Java side).
// Node and edge IDs are made here in the browser, so placing a step never waits on the server.

// WhatsApp's limit for a text message; platform-service's FlowChecker refuses longer ones under the same name
export const MAX_MESSAGE_LENGTH = 4096;
// The most the engine keeps of a value (platform-service FlowChecker.MAX_VALUE_LENGTH)
export const MAX_VALUE_LENGTH = 1000;

export type KeywordMatch = 'EXACT' | 'CONTAINS';

export interface Keyword {
  text: string;
  match: KeywordMatch;
}

// Where a node sits on the canvas, in canvas units (1 unit is 1 pixel at 100% zoom)
export interface Position {
  x: number;
  y: number;
}

// Where a flow starts: a customer message matching one of the keywords starts a run
export interface TriggerNode {
  id: string;
  type: 'trigger';
  position: Position;
  keywords: Keyword[];
}

// A free-form text message. text can hold {{contact.name}}, {{contact.phone}} and {{vars.<name>}}.
export interface SendMessageNode {
  id: string;
  type: 'sendMessage';
  position: Position;
  text: string;
}

// Sends text like a Send message, then waits: the customer's next text message is kept as variable, which later steps
// use as {{vars.<variable>}}
export interface AskQuestionNode {
  id: string;
  type: 'askQuestion';
  position: Position;
  text: string;
  variable: string;
}

export type ConditionOperator = 'IS' | 'IS_NOT' | 'CONTAINS' | 'IS_EMPTY' | 'IS_NOT_EMPTY' | 'GREATER_THAN' | 'LESS_THAN';

// Compares a kept answer with value and leaves by "yes" or "no". Text is compared trimmed and with case ignored; the
// number comparisons read the first number in the answer. IS_EMPTY and IS_NOT_EMPTY ignore value.
export interface ConditionNode {
  id: string;
  type: 'condition';
  position: Position;
  variable: string;
  operator: ConditionOperator;
  value: string;
}

// Keeps value (filled in like a message's text) under variable, and sends nothing
export interface SetVariableNode {
  id: string;
  type: 'setVariable';
  position: Position;
  variable: string;
  value: string;
}

export type FlowNode = TriggerNode | SendMessageNode | AskQuestionNode | ConditionNode | SetVariableNode;

export type NodeType = FlowNode['type'];

// A line from one node's output port to another node. An output with no line ends the run there.
export interface FlowEdge {
  id: string;
  from: string;
  port: string;
  to: string;
}

export interface FlowDefinition {
  nodes: FlowNode[];
  edges: FlowEdge[];
}

// A flow as the builder opens it. liveVersion is null while the bot is off.
export interface Flow {
  id: string;
  name: string;
  definition: FlowDefinition;
  liveVersion: number | null;
  updatedAt: string;
}

// One card on the Flows page
export interface FlowSummary {
  id: string;
  name: string;
  live: boolean;
  liveVersion: number | null;
  updatedAt: string;
}

// Something that stops a bot going live. nodeId is the step to fix, or null for the bot as a whole.
export interface FlowProblem {
  nodeId: string | null;
  message: string;
}

// The answer to Publish: the version that's now live
export interface PublishResult {
  version: number;
}

// Publish refused with 400: Spring's ProblemDetail plus what to fix
export interface PublishRefusal {
  detail?: string;
  problems?: FlowProblem[];
}

export interface SaveFlowRequest {
  name: string;
  definition: FlowDefinition;
}

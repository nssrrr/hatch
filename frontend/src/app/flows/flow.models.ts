// A flow definition as platform-service stores it and flow-engine runs it (com.hatch.events.flow on the Java side).
// Node and edge IDs are made here in the browser, so placing a step never waits on the server.

// WhatsApp's limit for a text message; platform-service's FlowChecker refuses longer ones under the same name
export const MAX_MESSAGE_LENGTH = 4096;
// The most the engine keeps of a value (platform-service FlowChecker.MAX_VALUE_LENGTH)
export const MAX_VALUE_LENGTH = 1000;

// The longest note a Hand over leaves for the team (platform-service FlowChecker.MAX_NOTE_LENGTH)
export const MAX_NOTE_LENGTH = 500;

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

// Sends one of the business's approved templates, which WhatsApp allows outside the 24-hour window too. header and body
// are its text as picked (header null unless it's text); headerValues and bodyValues fill its {{1}}, {{2}}… in order, and
// can hold the same placeholders as a message's text.
export interface SendTemplateNode {
  id: string;
  type: 'sendTemplate';
  position: Position;
  templateName: string;
  language: string;
  header: string | null;
  body: string;
  headerValues: string[];
  bodyValues: string[];
  // With waitForTap the run waits for a tap on one of quickReplies (the template's, as picked), each its own way out
  // plus other, and keeps the tapped text under variable if it's set
  waitForTap: boolean;
  quickReplies: string[];
  variable: string;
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

export type ParseKind = 'NUMBER' | 'EMAIL' | 'YES_NO';

// Looks for kind in the kept value called source and keeps what it finds under variable; leaves by "found" or "notFound".
// The rules are on PARSE_KINDS in step-choices.ts and on the Java ParseNode.
export interface ParseNode {
  id: string;
  type: 'parse';
  position: Position;
  source: string;
  kind: ParseKind;
  variable: string;
}

// One button of a Buttons step: id names its output, title is what the customer sees and taps
export interface Choice {
  id: string;
  title: string;
}

// Sends text with up to three buttons, then waits. Each button leaves by its own output; anything typed by other. The
// tapped title (or typed text) is kept under variable, when there is one.
export interface ButtonsNode {
  id: string;
  type: 'buttons';
  position: Position;
  text: string;
  choices: Choice[];
  variable: string;
}

// A List's choice has a line under its title, which can be empty
export interface ListChoice extends Choice {
  description: string;
}

// Sends text with up to ten choices behind a button labelled buttonLabel, then waits like Buttons
export interface ListNode {
  id: string;
  type: 'list';
  position: Position;
  text: string;
  buttonLabel: string;
  choices: ListChoice[];
  variable: string;
}

// Hands the chat to the team: the run ends, and bots stay quiet in this chat until someone hands it back. No outputs.
export interface HandOverNode {
  id: string;
  type: 'handOver';
  position: Position;
  note: string;
}

export type DelayUnit = 'MINUTES' | 'HOURS';

// Waits amount minutes or hours (1 minute to 24 hours), then carries on along next
export interface DelayNode {
  id: string;
  type: 'delay';
  position: Position;
  amount: number;
  unit: DelayUnit;
}

// Keeps the value at path in a Webhook's JSON answer under variable. path is names and list positions between dots,
// like order.status or items.0.name.
export interface WebhookSave {
  path: string;
  variable: string;
}

// POSTs the contact and the kept values to the business's own https:// address, then goes on by worked (a 2xx
// answer) or didntWork (anything else, or no answer in time). When it worked, it keeps what saves name.
export interface WebhookNode {
  id: string;
  type: 'webhook';
  position: Position;
  url: string;
  saves: WebhookSave[];
}

// FlowChecker.MAX_SAVES
export const MAX_WEBHOOK_SAVES = 10;

export type FlowNode = TriggerNode | SendMessageNode | SendTemplateNode | AskQuestionNode | ButtonsNode | ListNode | ConditionNode | SetVariableNode | ParseNode | HandOverNode | DelayNode | WebhookNode;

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

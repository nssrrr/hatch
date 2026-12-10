import { AskQuestionNode, ConditionOperator, FlowDefinition, FlowEdge, FlowNode, NodeType, Position, SetVariableNode } from './flow.models';

// The flow builder's logic as plain functions: what each kind of step looks like, how steps connect, and the canvas
// geometry. Every change returns a new definition, so the builder's signals see it, and leaves the old one untouched.

export const NODE_WIDTH = 260;
// Ports sit on the card's title row, so lines can be drawn without measuring the cards
export const PORT_OFFSET_Y = 30;
// Cards grow with their content; this is a typical height, only used to frame the flow when fitting it on screen
const TYPICAL_NODE_HEIGHT = 140;
const FIT_PADDING = 64;
const ID_LENGTH = 6;
const ID_ALPHABET = 'abcdefghijklmnopqrstuvwxyz0123456789';

export const MIN_ZOOM = 0.4;
export const MAX_ZOOM = 2;

// The drag-and-drop data type for a palette step dropped on the canvas
export const NODE_TYPE_MIME = 'application/x-hatch-node';

// Where the canvas is looking: the canvas point (0, 0) is drawn at (x, y) on screen, scaled by zoom
export interface View {
  x: number;
  y: number;
  zoom: number;
}

export interface NodeKind {
  type: NodeType;
  label: string;
  hint: string;
  // SVG path data for the kind's badge, drawn in a 24×24 box
  icon: string;
}

export interface OperatorChoice {
  operator: ConditionOperator;
  // Reads as the middle of a sentence: "guests is more than 8"
  label: string;
}

// A name the flow keeps a value under, and the steps that set it, in the flow's order
export interface KeptValue {
  name: string;
  setBy: (AskQuestionNode | SetVariableNode)[];
}

export interface EdgePath {
  id: string;
  path: string;
}

export const NODE_KINDS: Record<NodeType, NodeKind> = {
  trigger: { type: 'trigger', label: 'Trigger', hint: 'Starts the bot when a customer writes one of its keywords.', icon: 'M13 3 5 13h6l-1 8 8-10h-6z' },
  sendMessage: { type: 'sendMessage', label: 'Send message', hint: 'Sends a text message to the customer.', icon: 'M5 5h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-8l-4.5 3.5V16H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z' },
  askQuestion: { type: 'askQuestion', label: 'Ask question', hint: 'Asks the customer something and keeps their answer for later steps.', icon: 'M11.07 12.85c.77-1.39 2.25-2.21 3.11-3.44.91-1.29.4-3.7-2.18-3.7-1.69 0-2.52 1.28-2.87 2.34L6.54 6.96C7.25 4.83 9.18 3 11.99 3c2.35 0 3.96 1.07 4.78 2.41.7 1.15 1.11 3.3.03 4.9-1.2 1.77-2.35 2.31-2.97 3.45-.25.46-.35.76-.35 2.24h-2.89c-.01-.78-.13-2.05.48-3.15zM14 20c0 1.1-.9 2-2 2s-2-.9-2-2 .9-2 2-2 2 .9 2 2z' },
  condition: { type: 'condition', label: 'Condition', hint: 'Sends the customer one way or the other, depending on an answer.', icon: 'M14 4l2.29 2.29-2.88 2.88 1.42 1.42 2.88-2.88L20 10V4zm-4 0H4v6l2.29-2.29 4.71 4.7V20h2v-8.41l-5.29-5.3z' },
  setVariable: { type: 'setVariable', label: 'Set variable', hint: 'Keeps a value of your choosing for later steps, without sending anything.', icon: 'M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04a1 1 0 0 0 0-1.41l-2.34-2.34a1 1 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z' },
};

export const CONDITION_OPERATORS: OperatorChoice[] = [
  { operator: 'IS', label: 'is' },
  { operator: 'IS_NOT', label: 'is not' },
  { operator: 'CONTAINS', label: 'contains' },
  { operator: 'GREATER_THAN', label: 'is more than' },
  { operator: 'LESS_THAN', label: 'is less than' },
  { operator: 'IS_EMPTY', label: 'is empty' },
  { operator: 'IS_NOT_EMPTY', label: "isn't empty" },
];

const OPERATOR_LABELS = Object.fromEntries(CONDITION_OPERATORS.map((choice) => [choice.operator, choice.label])) as Record<ConditionOperator, string>;

export function operatorLabel(operator: ConditionOperator): string {
  return OPERATOR_LABELS[operator];
}

// Whether a Condition compares the answer with something, as platform-service's FlowChecker asks
export function comparesWithValue(operator: ConditionOperator): boolean {
  return operator !== 'IS_EMPTY' && operator !== 'IS_NOT_EMPTY';
}

export function comparesNumbers(operator: ConditionOperator): boolean {
  return operator === 'GREATER_THAN' || operator === 'LESS_THAN';
}

// The steps you can drag in. Not the trigger: every flow has exactly one, placed when the bot is hatched.
export type PaletteType = Exclude<NodeType, 'trigger'>;
export const PALETTE: PaletteType[] = ['sendMessage', 'askQuestion', 'condition', 'setVariable'];

const OUTPUT_PORTS: Record<NodeType, string[]> = { trigger: ['next'], sendMessage: ['next'], askQuestion: ['next'], condition: ['yes', 'no'], setVariable: ['next'] };

const NEW_NODES: Record<PaletteType, (id: string, position: Position) => FlowNode> = {
  sendMessage: (id, position) => ({ id, type: 'sendMessage', position, text: '' }),
  askQuestion: (id, position) => ({ id, type: 'askQuestion', position, text: '', variable: '' }),
  condition: (id, position) => ({ id, type: 'condition', position, variable: '', operator: 'IS', value: '' }),
  setVariable: (id, position) => ({ id, type: 'setVariable', position, variable: '', value: '' }),
};

// The same rule as platform-service's FlowChecker: what {{vars.<name>}} can hold
const VARIABLE_NAME = /^[A-Za-z][A-Za-z0-9_]{0,39}$/;

export function isVariableName(name: string): boolean {
  return VARIABLE_NAME.test(name);
}

// The names the flow's steps keep values under (questions' answers and Set variables), sorted, each with the steps that
// set it, for the variables panel. A name that isn't valid yet is left out: it can't be used until it's fixed.
export function keptValues(definition: FlowDefinition): KeptValue[] {
  const setters = new Map<string, KeptValue['setBy']>();
  for (const node of definition.nodes) {
    if (node.type !== 'askQuestion' && node.type !== 'setVariable') continue;
    if (!isVariableName(node.variable)) continue;
    setters.set(node.variable, [...(setters.get(node.variable) ?? []), node]);
  }
  const names = [...setters.keys()].sort();
  return names.map((name) => ({ name, setBy: setters.get(name)! }));
}

// Just the names, for the insert buttons and the Condition's list
export function keptVariables(definition: FlowDefinition): string[] {
  return keptValues(definition).map((value) => value.name);
}

export function outputPorts(node: FlowNode): string[] {
  return OUTPUT_PORTS[node.type];
}

// Every step but the trigger can be reached from another one
export function hasInput(node: FlowNode): boolean {
  return node.type !== 'trigger';
}

export function newId(prefix: string): string {
  const random = crypto.getRandomValues(new Uint8Array(ID_LENGTH));
  let id = prefix;
  for (const byte of random) id += ID_ALPHABET[byte % ID_ALPHABET.length];
  return id;
}

export function newNode(type: PaletteType, position: Position): FlowNode {
  return NEW_NODES[type](newId('n'), roundPosition(position));
}

export function findNode(definition: FlowDefinition, nodeId: string): FlowNode | undefined {
  return definition.nodes.find((node) => node.id === nodeId);
}

export function addNode(definition: FlowDefinition, node: FlowNode): FlowDefinition {
  return { ...definition, nodes: [...definition.nodes, node] };
}

export function replaceNode(definition: FlowDefinition, changed: FlowNode): FlowDefinition {
  return { ...definition, nodes: definition.nodes.map((node) => (node.id === changed.id ? changed : node)) };
}

export function moveNode(definition: FlowDefinition, nodeId: string, position: Position): FlowDefinition {
  const rounded = roundPosition(position);
  return { ...definition, nodes: definition.nodes.map((node) => (node.id === nodeId ? { ...node, position: rounded } : node)) };
}

// A line from an output to a step's input, if that line can exist. One line per output: a new one replaces the old.
export function connect(definition: FlowDefinition, from: string, port: string, to: string): FlowDefinition {
  if (!canConnect(definition, from, port, to)) return definition;
  const others = definition.edges.filter((edge) => edge.from !== from || edge.port !== port);
  const edge: FlowEdge = { id: newId('e'), from, port, to };
  return { ...definition, edges: [...others, edge] };
}

export function canConnect(definition: FlowDefinition, from: string, port: string, to: string): boolean {
  if (from === to) return false;
  const source = findNode(definition, from);
  const target = findNode(definition, to);
  if (!source || !target) return false;
  if (!hasInput(target)) return false;
  return outputPorts(source).includes(port);
}

// The trigger stays: a flow can't exist without one
export function isRemovable(node: FlowNode): boolean {
  return node.type !== 'trigger';
}

// Removes the node and every edge into or out of it
export function removeNode(definition: FlowDefinition, nodeId: string): FlowDefinition {
  const node = findNode(definition, nodeId);
  if (!node || !isRemovable(node)) return definition;
  const nodes = definition.nodes.filter((other) => other.id !== nodeId);
  const edges = definition.edges.filter((edge) => edge.from !== nodeId && edge.to !== nodeId);
  return { nodes, edges };
}

export function removeEdge(definition: FlowDefinition, edgeId: string): FlowDefinition {
  if (!definition.edges.some((edge) => edge.id === edgeId)) return definition;
  return { ...definition, edges: definition.edges.filter((edge) => edge.id !== edgeId) };
}

export function outputAnchor(node: FlowNode, port: string): Position {
  const index = Math.max(0, outputPorts(node).indexOf(port));
  return { x: node.position.x + NODE_WIDTH, y: node.position.y + PORT_OFFSET_Y * (index + 1) };
}

export function inputAnchor(node: FlowNode): Position {
  return { x: node.position.x, y: node.position.y + PORT_OFFSET_Y };
}

// A smooth S-curve from an output to an input. The bend grows with the distance, so long lines don't look kinked.
export function curve(start: Position, end: Position): string {
  const bend = Math.max(60, Math.abs(end.x - start.x) / 2);
  return `M ${start.x} ${start.y} C ${start.x + bend} ${start.y}, ${end.x - bend} ${end.y}, ${end.x} ${end.y}`;
}

export function edgePathsOf(definition: FlowDefinition): EdgePath[] {
  const paths: EdgePath[] = [];
  for (const edge of definition.edges) {
    const source = findNode(definition, edge.from);
    const target = findNode(definition, edge.to);
    if (!source || !target) continue;
    paths.push({ id: edge.id, path: curve(outputAnchor(source, edge.port), inputAnchor(target)) });
  }
  return paths;
}

export function clampZoom(zoom: number): number {
  return Math.min(MAX_ZOOM, Math.max(MIN_ZOOM, zoom));
}

// Zooms around a point on screen (relative to the canvas), so the spot under the cursor stays where it is
export function zoomAt(view: View, factor: number, point: Position): View {
  const zoom = clampZoom(view.zoom * factor);
  const scale = zoom / view.zoom;
  return { zoom, x: point.x - (point.x - view.x) * scale, y: point.y - (point.y - view.y) * scale };
}

// A point on screen (relative to the canvas) in canvas units
export function toCanvas(view: View, point: Position): Position {
  return { x: (point.x - view.x) / view.zoom, y: (point.y - view.y) / view.zoom };
}

// The view that shows every step with some room around it, never zoomed in past 100%
export function fitView(definition: FlowDefinition, width: number, height: number): View {
  if (definition.nodes.length === 0) return { x: FIT_PADDING, y: FIT_PADDING, zoom: 1 };
  const box = boundsOf(definition.nodes);
  const boxWidth = box.right - box.left;
  const boxHeight = box.bottom - box.top;
  const zoom = clampZoom(Math.min(1, (width - 2 * FIT_PADDING) / boxWidth, (height - 2 * FIT_PADDING) / boxHeight));
  return { zoom, x: (width - boxWidth * zoom) / 2 - box.left * zoom, y: (height - boxHeight * zoom) / 2 - box.top * zoom };
}

function boundsOf(nodes: FlowNode[]) {
  const box = { left: Infinity, top: Infinity, right: -Infinity, bottom: -Infinity };
  for (const node of nodes) {
    box.left = Math.min(box.left, node.position.x);
    box.top = Math.min(box.top, node.position.y);
    box.right = Math.max(box.right, node.position.x + NODE_WIDTH);
    box.bottom = Math.max(box.bottom, node.position.y + TYPICAL_NODE_HEIGHT);
  }
  return box;
}

// Whole canvas units keep the saved JSON tidy
function roundPosition(position: Position): Position {
  return { x: Math.round(position.x), y: Math.round(position.y) };
}

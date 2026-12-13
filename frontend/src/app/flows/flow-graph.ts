import { Choice, FlowDefinition, FlowEdge, FlowNode, ListChoice, NodeType, Position } from './flow.models';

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

// What a step is for. The palette lists the steps under these headings, and each has its own colour on the canvas.
export type StepGroup = 'start' | 'message' | 'question' | 'logic' | 'integration' | 'control';

export interface NodeKind {
  type: NodeType;
  group: StepGroup;
  label: string;
  hint: string;
  // SVG path data for the kind's badge, drawn in a 24×24 box
  icon: string;
}

export interface EdgePath {
  id: string;
  path: string;
}

export const NODE_KINDS: Record<NodeType, NodeKind> = {
  trigger: { type: 'trigger', group: 'start', label: 'Trigger', hint: 'Starts the bot when a customer writes one of its keywords.', icon: 'M13 3 5 13h6l-1 8 8-10h-6z' },
  sendMessage: { type: 'sendMessage', group: 'message', label: 'Send message', hint: 'Sends a text message to the customer.', icon: 'M5 5h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-8l-4.5 3.5V16H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z' },
  sendTemplate: { type: 'sendTemplate', group: 'message', label: 'Send template', hint: 'Sends one of your approved templates, with its blanks filled in. Works even after the 24-hour window.', icon: 'M4 4h16a2 2 0 0 1 2 2v12a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2zm0 4v10h16V8l-8 5-8-5zm0-2 8 5 8-5H4z' },
  askQuestion: { type: 'askQuestion', group: 'question', label: 'Ask question', hint: 'Asks the customer something and keeps their answer for later steps.', icon: 'M11.07 12.85c.77-1.39 2.25-2.21 3.11-3.44.91-1.29.4-3.7-2.18-3.7-1.69 0-2.52 1.28-2.87 2.34L6.54 6.96C7.25 4.83 9.18 3 11.99 3c2.35 0 3.96 1.07 4.78 2.41.7 1.15 1.11 3.3.03 4.9-1.2 1.77-2.35 2.31-2.97 3.45-.25.46-.35.76-.35 2.24h-2.89c-.01-.78-.13-2.05.48-3.15zM14 20c0 1.1-.9 2-2 2s-2-.9-2-2 .9-2 2-2 2 .9 2 2z' },
  buttons: { type: 'buttons', group: 'question', label: 'Buttons', hint: 'Sends a message with up to three buttons, and goes a different way for each one the customer taps.', icon: 'M5 4h14a3 3 0 0 1 0 6H5a3 3 0 0 1 0-6zm0 2a1 1 0 0 0 0 2h14a1 1 0 0 0 0-2H5zm0 8h14a3 3 0 0 1 0 6H5a3 3 0 0 1 0-6zm0 2a1 1 0 0 0 0 2h14a1 1 0 0 0 0-2H5z' },
  list: { type: 'list', group: 'question', label: 'List', hint: 'Sends a message with a menu of up to ten choices, and goes a different way for each one the customer picks.', icon: 'M3 5h2v2H3zm4 0h14v2H7zM3 11h2v2H3zm4 0h14v2H7zm-4 6h2v2H3zm4 0h14v2H7z' },
  condition: { type: 'condition', group: 'logic', label: 'Condition', hint: 'Sends the customer one way or the other, depending on an answer.', icon: 'M14 4l2.29 2.29-2.88 2.88 1.42 1.42 2.88-2.88L20 10V4zm-4 0H4v6l2.29-2.29 4.71 4.7V20h2v-8.41l-5.29-5.3z' },
  setVariable: { type: 'setVariable', group: 'logic', label: 'Set variable', hint: 'Keeps a value of your choosing for later steps, without sending anything.', icon: 'M3 17.25V21h3.75L17.81 9.94l-3.75-3.75L3 17.25zM20.71 7.04a1 1 0 0 0 0-1.41l-2.34-2.34a1 1 0 0 0-1.41 0l-1.83 1.83 3.75 3.75 1.83-1.83z' },
  delay: { type: 'delay', group: 'control', label: 'Delay', hint: 'Waits a few minutes or hours before the next step, like for a reminder.', icon: 'M15 1H9v2h6V1zm-4 13h2V8h-2v6zm8.03-6.61l1.42-1.42c-.43-.51-.9-.99-1.41-1.41l-1.42 1.42C16.07 4.74 14.12 4 12 4c-4.97 0-9 4.03-9 9s4.02 9 9 9 9-4.03 9-9c0-2.12-.74-4.07-1.97-5.61zM12 20c-3.87 0-7-3.13-7-7s3.13-7 7-7 7 3.13 7 7-3.13 7-7 7z' },
  handOver: { type: 'handOver', group: 'control', label: 'Hand over', hint: 'Hands the chat to your team in the inbox. Bots stay quiet until someone hands it back.', icon: 'M16 11a3 3 0 1 0 0-6 3 3 0 0 0 0 6zm-8 0a3 3 0 1 0 0-6 3 3 0 0 0 0 6zm0 2c-2.33 0-7 1.17-7 3.5V19h14v-2.5C15 14.17 10.33 13 8 13zm8 0c-.29 0-.62.02-.97.05 1.16.84 1.97 1.97 1.97 3.45V19h6v-2.5c0-2.33-4.67-3.5-7-3.5z' },
  webhook: { type: 'webhook', group: 'integration', label: 'Webhook', hint: 'Sends the customer\'s details and answers to your own system, and goes one way if it worked and another if it didn\'t.', icon: 'M16.01 7 16 3h-2v4h-4V3H8v4h-.01C7 6.99 6 7.99 6 8.99v5.49L9.5 18v3h5v-3l3.5-3.51v-5.5c0-1-1-2-1.99-1.99z' },
  parse: { type: 'parse', group: 'logic', label: 'Parse', hint: 'Finds a number, an email or a yes/no in an answer, so "we\'ll be 4" counts as 4.', icon: 'M15.5 14h-.79l-.28-.27A6.47 6.47 0 0 0 16 9.5 6.5 6.5 0 1 0 9.5 16c1.61 0 3.09-.59 4.23-1.57l.27.28v.79l5 4.99L20.49 19l-4.99-5zm-6 0C7.01 14 5 11.99 5 9.5S7.01 5 9.5 5 14 7.01 14 9.5 11.99 14 9.5 14z' },
};

// How a port is named on a card with more than one
const PORT_LABELS: Record<string, string> = { notFound: 'not found', didntWork: "didn't work" };

export function portLabel(port: string): string {
  return PORT_LABELS[port] ?? port;
}

// A button's or a list choice's output is named by its title, the way the customer sees it
export function portLabelOf(node: FlowNode, port: string): string {
  if (node.type !== 'buttons' && node.type !== 'list') return portLabel(port);
  const choice = node.choices.find((candidate) => candidate.id === port);
  if (!choice) return port;
  return choice.title.trim() || 'untitled';
}

// The steps you can drag in, under the palette's headings. Not the trigger: every flow has exactly one, placed when the
// bot is hatched.
export type PaletteType = Exclude<NodeType, 'trigger'>;

export interface PaletteGroup {
  group: StepGroup;
  label: string;
  types: PaletteType[];
}

export const PALETTE_GROUPS: PaletteGroup[] = [
  { group: 'message', label: 'Messages', types: ['sendMessage', 'sendTemplate'] },
  { group: 'question', label: 'Questions', types: ['askQuestion', 'buttons', 'list'] },
  { group: 'logic', label: 'Logic', types: ['condition', 'setVariable', 'parse'] },
  { group: 'integration', label: 'Integrations', types: ['webhook'] },
  { group: 'control', label: 'Timing and team', types: ['delay', 'handOver'] },
];

export const PALETTE: PaletteType[] = PALETTE_GROUPS.flatMap((group) => group.types);

// A Buttons or List step's outputs are its choices' IDs plus other, so they aren't listed here. A Send template that
// waits for a tap has its quick replies plus other instead of next (outputPorts).
const OUTPUT_PORTS: Record<Exclude<NodeType, 'buttons' | 'list'>, string[]> = { trigger: ['next'], sendMessage: ['next'], sendTemplate: ['next'], askQuestion: ['next'], condition: ['yes', 'no'], setVariable: ['next'], parse: ['found', 'notFound'], handOver: [], delay: ['next'], webhook: ['worked', 'didntWork'] };
export const OTHER = 'other';

const NEW_NODES: Record<PaletteType, (id: string, position: Position) => FlowNode> = {
  sendMessage: (id, position) => ({ id, type: 'sendMessage', position, text: '' }),
  sendTemplate: (id, position) => ({ id, type: 'sendTemplate', position, templateName: '', language: '', header: null, body: '', headerValues: [], bodyValues: [], waitForTap: false, quickReplies: [], variable: '' }),
  askQuestion: (id, position) => ({ id, type: 'askQuestion', position, text: '', variable: '' }),
  buttons: (id, position) => ({ id, type: 'buttons', position, text: '', choices: [newChoice()], variable: '' }),
  list: (id, position) => ({ id, type: 'list', position, text: '', buttonLabel: '', choices: [newListChoice()], variable: '' }),
  condition: (id, position) => ({ id, type: 'condition', position, variable: '', operator: 'IS', value: '' }),
  setVariable: (id, position) => ({ id, type: 'setVariable', position, variable: '', value: '' }),
  parse: (id, position) => ({ id, type: 'parse', position, source: '', kind: 'NUMBER', variable: '' }),
  handOver: (id, position) => ({ id, type: 'handOver', position, note: '' }),
  delay: (id, position) => ({ id, type: 'delay', position, amount: 5, unit: 'MINUTES' }),
  webhook: (id, position) => ({ id, type: 'webhook', position, url: '', saves: [] }),
};

export function outputPorts(node: FlowNode): string[] {
  if (node.type === 'buttons' || node.type === 'list') return [...node.choices.map((choice) => choice.id), OTHER];
  if (node.type === 'sendTemplate' && node.waitForTap) return [...node.quickReplies, OTHER];
  return OUTPUT_PORTS[node.type];
}

// A draft saved before Send template could wait for a tap (011) has none of those fields, and one saved before a Webhook
// could keep values (013, slice 2) has no saves
export function withDefaults(definition: FlowDefinition | null): FlowDefinition | null {
  if (!definition) return null;
  return { ...definition, nodes: definition.nodes.map(withNodeDefaults) };
}

function withNodeDefaults(node: FlowNode): FlowNode {
  if (node.type === 'webhook') return { ...node, saves: node.saves ?? [] };
  if (node.type !== 'sendTemplate') return node;
  return { ...node, waitForTap: node.waitForTap ?? false, quickReplies: node.quickReplies ?? [], variable: node.variable ?? '' };
}

export function newChoice(): Choice {
  return { id: newId('c'), title: '' };
}

export function newListChoice(): ListChoice {
  return { ...newChoice(), description: '' };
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

// A line from an output the step no longer has (a removed button) goes with it
export function replaceNode(definition: FlowDefinition, changed: FlowNode): FlowDefinition {
  const nodes = definition.nodes.map((node) => (node.id === changed.id ? changed : node));
  const ports = outputPorts(changed);
  const edges = definition.edges.filter((edge) => edge.from !== changed.id || ports.includes(edge.port));
  return { ...definition, nodes, edges };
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

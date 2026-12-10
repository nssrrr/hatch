import { FlowDefinition, FlowEdge, FlowNode, NodeType, Position } from './flow.models';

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

export interface EdgePath {
  id: string;
  path: string;
}

export const NODE_KINDS: Record<NodeType, NodeKind> = {
  trigger: { type: 'trigger', label: 'Trigger', hint: 'Starts the bot when a customer writes one of its keywords.', icon: 'M13 3 5 13h6l-1 8 8-10h-6z' },
  sendMessage: { type: 'sendMessage', label: 'Send message', hint: 'Sends a text message to the customer.', icon: 'M5 5h14a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-8l-4.5 3.5V16H5a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1z' },
};

// The steps you can drag in. Not the trigger: every flow has exactly one, placed when the bot is hatched.
export type PaletteType = Exclude<NodeType, 'trigger'>;
export const PALETTE: PaletteType[] = ['sendMessage'];

const OUTPUT_PORTS: Record<NodeType, string[]> = { trigger: ['next'], sendMessage: ['next'] };

const NEW_NODES: Record<PaletteType, (id: string, position: Position) => FlowNode> = {
  sendMessage: (id, position) => ({ id, type: 'sendMessage', position, text: '' }),
};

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

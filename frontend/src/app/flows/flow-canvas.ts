import { afterNextRender, Component, computed, ElementRef, input, output, signal, viewChild } from '@angular/core';
import { FlowNodeCard, LineStart } from './flow-node-card';
import { fitView, linesOf, NODE_TYPE_MIME, NODE_WIDTH, outputAnchor, PaletteType, PALETTE, PORT_OFFSET_Y, toCanvas, View, zoomAt } from './flow-graph';
import { NO_PROBLEMS } from './flow-problems';
import { FlowDefinition, FlowNode, Position } from './flow.models';

// A pointer has to travel this far (in screen pixels) before a press counts as a drag rather than a click
const DRAG_THRESHOLD = 4;
const WHEEL_ZOOM_SPEED = 0.0015;
const BUTTON_ZOOM_STEP = 1.2;

export interface NodeMove {
  nodeId: string;
  position: Position;
}

export interface NewLine {
  from: string;
  port: string;
  to: string;
}

export interface NodeDrop {
  type: PaletteType;
  position: Position;
}

type Gesture = PanGesture | NodeGesture | LineGesture;

interface PanGesture {
  kind: 'pan';
  pointerId: number;
  start: Position;
  startView: View;
  moved: boolean;
}

interface NodeGesture {
  kind: 'node';
  pointerId: number;
  nodeId: string;
  start: Position;
  startPosition: Position;
  moved: boolean;
}

interface LineGesture {
  kind: 'line';
  pointerId: number;
  from: string;
  port: string;
}

// The builder's canvas: pan, zoom, move steps, draw lines between them, drop new steps from the palette.
// It owns only the view and the gesture in progress. Every change to the flow goes out as an event, and the builder page
// applies it to the draft. All pointer moves are captured on the viewport, so a drag carries on when the pointer leaves a card.
@Component({
  selector: 'hatch-flow-canvas',
  imports: [FlowNodeCard],
  templateUrl: './flow-canvas.html',
  styleUrl: './flow-canvas.scss',
})
export class FlowCanvas {
  readonly definition = input.required<FlowDefinition>();
  readonly selectedId = input<string | null>(null);
  // Each step's problems from the last refused Publish, shown on its card
  readonly problems = input<ReadonlyMap<string, readonly string[]>>(new Map());

  readonly nodeMoved = output<NodeMove>();
  readonly lineDrawn = output<NewLine>();
  readonly selected = output<string | null>();
  readonly deleteRequested = output<void>();
  readonly nodeDropped = output<NodeDrop>();

  private readonly viewport = viewChild.required<ElementRef<HTMLElement>>('viewport');
  private gesture: Gesture | null = null;

  protected readonly view = signal<View>({ x: 0, y: 0, zoom: 1 });
  // The line being drawn from an output to the pointer, in canvas units
  protected readonly loosePath = signal<string | null>(null);
  protected readonly lines = computed(() => linesOf(this.definition()));
  protected readonly worldTransform = computed(() => transformOf(this.view()));
  protected readonly zoomLabel = computed(() => `${Math.round(this.view().zoom * 100)}%`);
  protected readonly isEmpty = computed(() => this.definition().nodes.length <= 1);

  constructor() {
    afterNextRender(() => this.fit());
  }

  fit(): void {
    const box = this.viewport().nativeElement.getBoundingClientRect();
    this.view.set(fitView(this.definition(), box.width, box.height));
  }

  // Where a step added by clicking in the palette goes: the middle of what's on screen, nudged so new steps don't stack exactly
  visibleCentre(): Position {
    const box = this.viewport().nativeElement.getBoundingClientRect();
    const centre = toCanvas(this.view(), { x: box.width / 2, y: box.height / 2 });
    const nudge = (this.definition().nodes.length % 5) * 24;
    return { x: centre.x - NODE_WIDTH / 2 + nudge, y: centre.y - PORT_OFFSET_Y + nudge };
  }

  protected problemsOf(nodeId: string): readonly string[] {
    return this.problems().get(nodeId) ?? NO_PROBLEMS;
  }

  protected zoomIn(): void {
    this.zoomAroundCentre(BUTTON_ZOOM_STEP);
  }

  protected zoomOut(): void {
    this.zoomAroundCentre(1 / BUTTON_ZOOM_STEP);
  }

  protected startPan(event: PointerEvent): void {
    if (event.button !== 0) return;
    this.capture(event);
    this.gesture = { kind: 'pan', pointerId: event.pointerId, start: screenPoint(event), startView: this.view(), moved: false };
  }

  protected startNodeDrag(event: PointerEvent, node: FlowNode): void {
    if (event.button !== 0) return;
    event.stopPropagation();
    this.capture(event);
    this.selected.emit(node.id);
    this.gesture = { kind: 'node', pointerId: event.pointerId, nodeId: node.id, start: screenPoint(event), startPosition: node.position, moved: false };
  }

  protected startLine(start: LineStart, node: FlowNode): void {
    this.capture(start.event);
    this.gesture = { kind: 'line', pointerId: start.event.pointerId, from: node.id, port: start.port };
    this.drawLooseLine(node, start.port, start.event);
  }

  protected selectLine(event: PointerEvent, lineId: string): void {
    if (event.button !== 0) return;
    event.stopPropagation();
    this.selected.emit(lineId);
  }

  protected onPointerMove(event: PointerEvent): void {
    const gesture = this.gesture;
    if (!gesture || gesture.pointerId !== event.pointerId) return;
    switch (gesture.kind) {
      case 'pan':
        this.pan(gesture, event);
        return;
      case 'node':
        this.dragNode(gesture, event);
        return;
      case 'line':
        this.followLine(gesture, event);
        return;
    }
  }

  protected onPointerUp(event: PointerEvent): void {
    const gesture = this.gesture;
    if (!gesture || gesture.pointerId !== event.pointerId) return;
    this.gesture = null;
    if (gesture.kind === 'pan' && !gesture.moved) this.selected.emit(null);
    if (gesture.kind === 'line') this.finishLine(gesture, event);
  }

  protected onPointerCancel(): void {
    this.gesture = null;
    this.loosePath.set(null);
  }

  protected onWheel(event: WheelEvent): void {
    event.preventDefault();
    const factor = Math.exp(-event.deltaY * WHEEL_ZOOM_SPEED);
    this.view.update((view) => zoomAt(view, factor, this.viewportPoint(event)));
  }

  protected onKeydown(event: KeyboardEvent): void {
    if (event.key === 'Delete' || event.key === 'Backspace') {
      event.preventDefault();
      this.deleteRequested.emit();
      return;
    }
    if (event.key === 'Escape') this.selected.emit(null);
  }

  protected allowDrop(event: DragEvent): void {
    if (!event.dataTransfer?.types.includes(NODE_TYPE_MIME)) return;
    event.preventDefault();
    event.dataTransfer.dropEffect = 'copy';
  }

  // The new step lands with its title row under the pointer
  protected drop(event: DragEvent): void {
    const type = event.dataTransfer?.getData(NODE_TYPE_MIME) as PaletteType | undefined;
    if (!type || !PALETTE.includes(type)) return;
    event.preventDefault();
    const point = toCanvas(this.view(), this.viewportPoint(event));
    this.nodeDropped.emit({ type, position: { x: point.x - NODE_WIDTH / 2, y: point.y - PORT_OFFSET_Y } });
  }

  private pan(gesture: PanGesture, event: PointerEvent): void {
    const dx = event.clientX - gesture.start.x;
    const dy = event.clientY - gesture.start.y;
    gesture.moved = gesture.moved || travelled(dx, dy);
    if (!gesture.moved) return;
    this.view.set({ ...gesture.startView, x: gesture.startView.x + dx, y: gesture.startView.y + dy });
  }

  private dragNode(gesture: NodeGesture, event: PointerEvent): void {
    const dx = event.clientX - gesture.start.x;
    const dy = event.clientY - gesture.start.y;
    gesture.moved = gesture.moved || travelled(dx, dy);
    if (!gesture.moved) return;
    const zoom = this.view().zoom;
    this.nodeMoved.emit({ nodeId: gesture.nodeId, position: { x: gesture.startPosition.x + dx / zoom, y: gesture.startPosition.y + dy / zoom } });
  }

  private followLine(gesture: LineGesture, event: PointerEvent): void {
    const node = this.definition().nodes.find((candidate) => candidate.id === gesture.from);
    if (!node) return;
    this.drawLooseLine(node, gesture.port, event);
  }

  private drawLooseLine(node: FlowNode, port: string, event: PointerEvent): void {
    const end = toCanvas(this.view(), this.viewportPoint(event));
    const start = outputAnchor(node, port);
    this.loosePath.set(`M ${start.x} ${start.y} L ${end.x} ${end.y}`);
  }

  // The line connects to whichever card the pointer is over when it's let go
  private finishLine(gesture: LineGesture, event: PointerEvent): void {
    this.loosePath.set(null);
    const card = document.elementFromPoint(event.clientX, event.clientY)?.closest('[data-node-id]');
    const to = card?.getAttribute('data-node-id');
    if (!to) return;
    this.lineDrawn.emit({ from: gesture.from, port: gesture.port, to });
  }

  private zoomAroundCentre(factor: number): void {
    const box = this.viewport().nativeElement.getBoundingClientRect();
    this.view.update((view) => zoomAt(view, factor, { x: box.width / 2, y: box.height / 2 }));
  }

  // No focus() here: a press already focuses the viewport (it has a tabindex), and focus set from script makes Chrome
  // draw the keyboard focus ring on every click (009, Bugs fixed)
  private capture(event: PointerEvent): void {
    this.viewport().nativeElement.setPointerCapture(event.pointerId);
  }

  private viewportPoint(event: MouseEvent): Position {
    const box = this.viewport().nativeElement.getBoundingClientRect();
    return { x: event.clientX - box.left, y: event.clientY - box.top };
  }
}

function screenPoint(event: PointerEvent): Position {
  return { x: event.clientX, y: event.clientY };
}

function travelled(dx: number, dy: number): boolean {
  return Math.hypot(dx, dy) >= DRAG_THRESHOLD;
}

function transformOf(view: View): string {
  return `translate(${view.x}px, ${view.y}px) scale(${view.zoom})`;
}

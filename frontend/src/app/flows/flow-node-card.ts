import { Component, computed, input, output } from '@angular/core';
import { hasInput, NODE_KINDS, outputPorts } from './flow-graph';
import { FlowNode } from './flow.models';

export interface LineStart {
  event: PointerEvent;
  port: string;
}

// One step on the canvas. It only shows the step: the canvas moves it, and the inspector edits it.
// data-node-id is how the canvas finds the card under the pointer when a line is dropped on it.
@Component({
  selector: 'hatch-flow-node-card',
  templateUrl: './flow-node-card.html',
  styleUrl: './flow-node-card.scss',
  host: { '[attr.data-node-id]': 'node().id', '[attr.data-type]': 'node().type', '[class.is-selected]': 'selected()', '[class.has-problems]': 'hasProblems()', '[style.left.px]': 'node().position.x', '[style.top.px]': 'node().position.y' },
})
export class FlowNodeCard {
  readonly node = input.required<FlowNode>();
  readonly selected = input(false);
  // What a refused Publish said about this step. The card only flags it; the inspector says what to fix.
  readonly problems = input<readonly string[]>([]);
  readonly lineStarted = output<LineStart>();

  protected readonly hasProblems = computed(() => this.problems().length > 0);
  protected readonly problemsLabel = computed(() => this.problems().join(' '));
  protected readonly kind = computed(() => NODE_KINDS[this.node().type]);
  protected readonly ports = computed(() => outputPorts(this.node()));
  protected readonly hasInput = computed(() => hasInput(this.node()));
  protected readonly isTrigger = computed(() => this.node().type === 'trigger');
  protected readonly keywords = computed(() => keywordsOf(this.node()));
  protected readonly message = computed(() => messageOf(this.node()));

  protected startLine(event: PointerEvent, port: string): void {
    if (event.button !== 0) return;
    event.stopPropagation();
    this.lineStarted.emit({ event, port });
  }
}

function keywordsOf(node: FlowNode): string[] {
  if (node.type !== 'trigger') return [];
  return node.keywords.map((keyword) => keyword.text);
}

function messageOf(node: FlowNode): string {
  if (node.type !== 'sendMessage') return '';
  return node.text;
}

import { Component, computed, input, output } from '@angular/core';
import { AskQuestionCardBody } from './ask-question-card-body';
import { ConditionCardBody } from './condition-card-body';
import { SetVariableCardBody } from './set-variable-card-body';
import { HandOverCardBody } from './hand-over-card-body';
import { DelayCardBody } from './delay-card-body';
import { WebhookCardBody } from './webhook-card-body';
import { SendTemplateCardBody } from './send-template-card-body';
import { hasInput, NODE_KINDS, outputPorts, portLabelOf } from './flow-graph';
import { ButtonsCardBody } from './buttons-card-body';
import { ListCardBody } from './list-card-body';
import { FlowNode } from './flow.models';
import { ParseCardBody } from './parse-card-body';
import { SendMessageCardBody } from './send-message-card-body';
import { TriggerCardBody } from './trigger-card-body';

export interface EdgeStart {
  event: PointerEvent;
  port: string;
}

// One node on the canvas: the title row with its ports here, and what's under it from the card body for its type.
// It only shows the node: the canvas moves it, and the inspector edits it.
// data-node-id is how the canvas finds the card under the pointer when an edge is dropped on it.
@Component({
  selector: 'hatch-flow-node-card',
  imports: [TriggerCardBody, SendMessageCardBody, SendTemplateCardBody, AskQuestionCardBody, ButtonsCardBody, ListCardBody, ConditionCardBody, SetVariableCardBody, ParseCardBody, HandOverCardBody, DelayCardBody, WebhookCardBody],
  templateUrl: './flow-node-card.html',
  styleUrl: './flow-node-card.scss',
  host: { '[attr.data-node-id]': 'node().id', '[attr.data-type]': 'node().type', '[attr.data-group]': 'kind().group', '[attr.data-waits]': 'waitsForTap() || null', '[class.is-selected]': 'selected()', '[class.has-problems]': 'hasProblems()', '[style.left.px]': 'node().position.x', '[style.top.px]': 'node().position.y' },
})
export class FlowNodeCard {
  readonly node = input.required<FlowNode>();
  readonly selected = input(false);
  // What a refused Publish said about this step. The card only flags it; the inspector says what to fix.
  readonly problems = input<readonly string[]>([]);
  readonly edgeStarted = output<EdgeStart>();

  protected readonly hasProblems = computed(() => this.problems().length > 0);
  protected readonly problemsLabel = computed(() => this.problems().join(' '));
  protected readonly problemsAriaLabel = computed(() => 'Needs fixing: ' + this.problemsLabel());
  protected readonly kind = computed(() => NODE_KINDS[this.node().type]);
  protected readonly ports = computed(() => outputPorts(this.node()));
  protected readonly waitsForTap = computed(() => {
    const node = this.node();
    return node.type === 'sendTemplate' && node.waitForTap;
  });
  // A card with one output needs no names on it; a card with several names each one
  protected readonly labelledPorts = computed(() => (this.ports().length > 1 ? this.ports().map((port) => portLabelOf(this.node(), port)) : []));
  protected readonly hasInput = computed(() => hasInput(this.node()));

  protected startEdge(event: PointerEvent, port: string): void {
    if (event.button !== 0) return;
    event.stopPropagation();
    this.edgeStarted.emit({ event, port });
  }
}


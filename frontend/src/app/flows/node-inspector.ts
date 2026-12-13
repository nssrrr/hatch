import { Component, computed, input, output } from '@angular/core';
import { AskQuestionInspector } from './ask-question-inspector';
import { ButtonsInspector } from './buttons-inspector';
import { ListInspector } from './list-inspector';
import { ConditionInspector } from './condition-inspector';
import { ParseInspector } from './parse-inspector';
import { SetVariableInspector } from './set-variable-inspector';
import { HandOverInspector } from './hand-over-inspector';
import { DelayInspector } from './delay-inspector';
import { WebhookInspector } from './webhook-inspector';
import { SendTemplateInspector } from './send-template-inspector';
import { isRemovable, NODE_KINDS } from './flow-graph';
import { FlowNode } from './flow.models';
import { SendMessageInspector } from './send-message-inspector';
import { TriggerInspector } from './trigger-inspector';

// The side panel for the selected node: its title, what a refused Publish said about it, the inspector for its type, and
// Delete. Each edit goes out as a whole new node; the builder page puts it in the draft.
@Component({
  selector: 'hatch-node-inspector',
  imports: [TriggerInspector, SendMessageInspector, SendTemplateInspector, AskQuestionInspector, ButtonsInspector, ListInspector, ConditionInspector, SetVariableInspector, ParseInspector, HandOverInspector, DelayInspector, WebhookInspector],
  templateUrl: './node-inspector.html',
  styleUrl: './node-inspector.scss',
})
export class NodeInspector {
  readonly node = input.required<FlowNode>();
  // What the last refused Publish said about this node
  readonly problems = input<readonly string[]>([]);
  // The names the flow keeps answers under, for the insert buttons
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<FlowNode>();
  readonly deleted = output<void>();

  protected readonly kind = computed(() => NODE_KINDS[this.node().type]);
  protected readonly hasProblems = computed(() => this.problems().length > 0);
  protected readonly removable = computed(() => isRemovable(this.node()));
}

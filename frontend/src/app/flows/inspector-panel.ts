import { Component, computed, input, output } from '@angular/core';
import { Mascot } from '../shared/mascot/mascot';
import { FlowNode } from './flow.models';
import { NodeInspector } from './node-inspector';

// The builder's right-hand panel: the selected node's inspector, the selected edge, or tips when nothing is selected.
// deleted means "delete whatever is selected"; the builder page knows which it is.
@Component({
  selector: 'hatch-inspector-panel',
  imports: [Mascot, NodeInspector],
  templateUrl: './inspector-panel.html',
  styleUrl: './inspector-panel.scss',
})
export class InspectorPanel {
  readonly node = input<FlowNode | undefined>(undefined);
  // What the last refused Publish said about the selected node
  readonly problems = input<readonly string[]>([]);
  readonly variables = input<readonly string[]>([]);
  readonly edgeSelected = input(false);
  readonly changed = output<FlowNode>();
  readonly deleted = output<void>();

  protected readonly nothingSelected = computed(() => !this.node() && !this.edgeSelected());
}

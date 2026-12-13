import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, input, linkedSignal, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Mascot } from '../shared/mascot/mascot';
import { ProblemDetail } from '../shared/problem-detail';
import { BuilderAlerts } from './builder-alerts';
import { DraftAutosave, SaveState } from './draft-autosave';
import { FlowCanvas, NewEdge, NodeDrop, NodeMove } from './flow-canvas';
import { addNode, connect, findNode, moveNode, newNode, PaletteType, removeEdge, removeNode, replaceNode, withDefaults } from './flow-graph';
import { NO_PROBLEMS, problemsByNode, withoutProblemsOf } from './flow-problems';
import { FlowDefinition, FlowNode, FlowProblem, PublishRefusal } from './flow.models';
import { FlowsService } from './flows.service';
import { InspectorPanel } from './inspector-panel';
import { NodePalette } from './node-palette';
import { TextInsertion } from './text-insertion';
import { variablesOf } from './flow-variables';
import { VariablesPanel } from './variables-panel';
import { PublishCelebration } from './publish-celebration';

type PublishState = 'idle' | 'publishing' | 'turningOff';

const SAVE_LABELS: Record<SaveState, string> = { saved: 'Saved', unsaved: 'Unsaved changes', saving: 'Saving…', failed: 'Not saved' };

// The flow builder. It loads the flow once and then owns the draft: every change from the canvas, the palette or the
// inspector replaces the draft (see flow-graph.ts), and DraftAutosave saves it.
// Publish saves whatever is still waiting first, so it always publishes what's on screen. A refused Publish marks the
// nodes to fix; a node's marks go as soon as it changes, and Publish checks everything again.
@Component({
  selector: 'hatch-flow-builder-page',
  imports: [RouterLink, Mascot, BuilderAlerts, FlowCanvas, NodePalette, VariablesPanel, InspectorPanel, PublishCelebration],
  // One per page, shared by the variables panel and the inspector's text box
  providers: [TextInsertion],
  templateUrl: './flow-builder-page.html',
  styleUrl: './flow-builder-page.scss',
})
export class FlowBuilderPage {
  private readonly flowsService = inject(FlowsService);

  // From the route, /flows/:id
  readonly id = input.required<string>();

  private readonly canvas = viewChild(FlowCanvas);
  protected readonly flow = this.flowsService.flow(() => this.id());
  private readonly loaded = computed(() => (this.flow.hasValue() ? this.flow.value() : undefined));

  protected readonly name = linkedSignal(() => this.loaded()?.name ?? '');
  protected readonly definition = linkedSignal<FlowDefinition | null>(() => withDefaults(this.loaded()?.definition ?? null));
  protected readonly selectedId = signal<string | null>(null);
  private readonly autosave = new DraftAutosave((draft) => this.flowsService.save(this.id(), draft));
  protected readonly saveState = this.autosave.state;
  protected readonly saveError = this.autosave.error;

  protected readonly liveVersion = linkedSignal(() => this.loaded()?.liveVersion ?? null);
  protected readonly publishState = signal<PublishState>('idle');
  protected readonly problems = signal<FlowProblem[]>([]);
  protected readonly publishError = signal<string | null>(null);
  // The version that just went live, while its celebration is open
  protected readonly celebrating = signal<number | null>(null);

  protected readonly saveLabel = computed(() => SAVE_LABELS[this.saveState()]);
  protected readonly isLive = computed(() => this.liveVersion() !== null);
  protected readonly liveLabel = computed(() => liveLabelOf(this.liveVersion()));
  protected readonly publishLabel = computed(() => publishLabelOf(this.publishState(), this.isLive()));
  protected readonly turnOffLabel = computed(() => (this.publishState() === 'turningOff' ? 'Turning off…' : 'Turn off'));
  protected readonly busy = computed(() => this.publishState() !== 'idle');
  protected readonly nodeProblems = computed(() => problemsByNode(this.problems()));
  protected readonly selectedProblems = computed(() => this.nodeProblems().get(this.selectedId() ?? '') ?? NO_PROBLEMS);
  protected readonly opening = computed(() => this.flow.isLoading() && !this.definition());
  protected readonly loadFailed = computed(() => this.flow.error() !== undefined);
  protected readonly selectedNode = computed(() => this.nodeById(this.selectedId()));
  protected readonly variables = computed(() => variablesOf(this.definition() ?? { nodes: [], edges: [] }));
  protected readonly variableNames = computed(() => this.variables().map((variable) => variable.name));
  protected readonly isEdgeSelected = computed(() => this.edgeSelected());

  constructor() {
    inject(DestroyRef).onDestroy(() => this.autosave.flush());
  }

  protected rename(name: string): void {
    this.name.set(name);
    this.changed();
  }

  protected applyMove(move: NodeMove): void {
    this.edit((definition) => moveNode(definition, move.nodeId, move.position));
  }

  protected connectNodes(edge: NewEdge): void {
    this.edit((definition) => connect(definition, edge.from, edge.port, edge.to));
    this.clearProblems([edge.from, edge.to]);
  }

  protected dropNode(drop: NodeDrop): void {
    this.addNodeAt(drop.type, drop.position);
  }

  protected addNodeInView(type: PaletteType): void {
    const canvas = this.canvas();
    if (!canvas) return;
    this.addNodeAt(type, canvas.visibleCentre());
  }

  protected changeNode(node: FlowNode): void {
    this.edit((definition) => replaceNode(definition, node));
    this.clearProblems([node.id]);
  }

  // Whatever is selected: a step or a line. The trigger can't be deleted, so it stays selected.
  protected deleteSelected(): void {
    const selectedId = this.selectedId();
    if (!selectedId) return;
    const before = this.definition();
    this.edit((definition) => removeSelected(definition, selectedId));
    if (this.definition() !== before) this.selectedId.set(null);
  }

  protected select(id: string | null): void {
    this.selectedId.set(id);
  }

  protected publish(): void {
    if (this.busy()) return;
    this.publishState.set('publishing');
    this.publishError.set(null);
    this.autosave.whenSaved(() => this.sendPublish(), () => this.publishState.set('idle'));
  }

  protected closeCelebration(): void {
    this.celebrating.set(null);
  }

  protected turnOff(): void {
    if (this.busy()) return;
    this.publishState.set('turningOff');
    this.publishError.set(null);
    this.flowsService.unpublish(this.id()).subscribe({ next: () => this.turnedOff(), error: (failure: HttpErrorResponse) => this.publishFailed(failure) });
  }

  private addNodeAt(type: PaletteType, position: { x: number; y: number }): void {
    const node = newNode(type, position);
    this.edit((definition) => addNode(definition, node));
    this.selectedId.set(node.id);
  }

  private edit(change: (definition: FlowDefinition) => FlowDefinition): void {
    const current = this.definition();
    if (!current) return;
    const next = change(current);
    if (next === current) return;
    this.definition.set(next);
    this.changed();
  }

  private changed(): void {
    const definition = this.definition();
    if (!definition) return;
    this.autosave.changed({ name: this.name(), definition });
  }

  private sendPublish(): void {
    this.flowsService.publish(this.id()).subscribe({ next: (result) => this.published(result.version), error: (failure: HttpErrorResponse) => this.publishFailed(failure) });
  }

  private published(version: number): void {
    this.publishState.set('idle');
    this.problems.set([]);
    this.liveVersion.set(version);
    this.celebrating.set(version);
  }

  private turnedOff(): void {
    this.publishState.set('idle');
    this.liveVersion.set(null);
  }

  // A refusal with problems marks the steps and opens the first one in the inspector. Anything else is a plain error.
  private publishFailed(failure: HttpErrorResponse): void {
    this.publishState.set('idle');
    const problems = (failure.error as PublishRefusal | null)?.problems ?? [];
    this.problems.set(problems);
    if (problems.length === 0) {
      this.publishError.set(explainPublish(failure));
      return;
    }
    this.selectFirstNodeWithAProblem(problems);
  }

  private selectFirstNodeWithAProblem(problems: FlowProblem[]): void {
    const first = problems.find((problem) => problem.nodeId !== null && this.nodeById(problem.nodeId));
    if (!first) return;
    this.selectedId.set(first.nodeId);
  }

  private clearProblems(nodeIds: string[]): void {
    this.problems.update((problems) => withoutProblemsOf(problems, nodeIds));
  }

  private nodeById(id: string | null): FlowNode | undefined {
    const definition = this.definition();
    if (!id || !definition) return undefined;
    return findNode(definition, id);
  }

  private edgeSelected(): boolean {
    const id = this.selectedId();
    const definition = this.definition();
    if (!id || !definition) return false;
    return definition.edges.some((edge) => edge.id === id);
  }
}

function removeSelected(definition: FlowDefinition, id: string): FlowDefinition {
  if (findNode(definition, id)) return removeNode(definition, id);
  return removeEdge(definition, id);
}

function explainPublish(failure: HttpErrorResponse): string {
  const detail = (failure.error as ProblemDetail | null)?.detail;
  if (detail) return detail;
  return "Couldn't reach Hatch just now. Your bot is as it was: try again in a moment.";
}

function liveLabelOf(version: number | null): string {
  if (version === null) return 'Draft';
  return `Live · v${version}`;
}

function publishLabelOf(state: PublishState, isLive: boolean): string {
  if (state === 'publishing') return 'Publishing…';
  if (isLive) return 'Publish changes';
  return 'Publish';
}

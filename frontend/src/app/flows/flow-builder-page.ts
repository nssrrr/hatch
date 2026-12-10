import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, input, linkedSignal, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Mascot } from '../shared/mascot/mascot';
import { ProblemDetail } from '../shared/problem-detail';
import { FlowCanvas, NewLine, NodeDrop, NodeMove } from './flow-canvas';
import { addNode, connect, findNode, moveNode, newNode, PaletteType, removeEdge, removeNode, replaceNode } from './flow-graph';
import { NO_PROBLEMS, problemsByStep, problemsOfTheBot, withoutProblemsOf } from './flow-problems';
import { FlowDefinition, FlowNode, FlowProblem, PublishRefusal } from './flow.models';
import { FlowsService } from './flows.service';
import { NodeInspector } from './node-inspector';
import { NodePalette } from './node-palette';
import { PublishCelebration } from './publish-celebration';

// Saves once the builder has been quiet this long, so a drag or a sentence is one save, not fifty
export const AUTOSAVE_DELAY_MS = 800;

type SaveState = 'saved' | 'waiting' | 'saving' | 'failed';

type PublishState = 'idle' | 'publishing' | 'turningOff';

const SAVE_LABELS: Record<SaveState, string> = { saved: 'Saved', waiting: 'Unsaved changes', saving: 'Saving…', failed: 'Not saved' };

// The flow builder. It loads the flow once and then owns the draft: every change from the canvas, the palette or the
// inspector replaces the draft (see flow-graph.ts) and saves after a quiet moment. Last save wins.
// Publish saves whatever is still waiting first, so it always publishes what's on screen. A refused Publish marks the
// steps to fix; a step's marks go as soon as it changes, and Publish checks everything again.
@Component({
  selector: 'hatch-flow-builder-page',
  imports: [RouterLink, Mascot, FlowCanvas, NodePalette, NodeInspector, PublishCelebration],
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
  protected readonly definition = linkedSignal<FlowDefinition | null>(() => this.loaded()?.definition ?? null);
  protected readonly selectedId = signal<string | null>(null);
  protected readonly saveState = signal<SaveState>('saved');
  protected readonly saveError = signal<string | null>(null);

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
  protected readonly stepProblems = computed(() => problemsByStep(this.problems()));
  protected readonly botProblems = computed(() => problemsOfTheBot(this.problems()));
  protected readonly problemsTitle = computed(() => (this.stepProblems().size > 0 ? 'Not live yet. Fix the steps marked in red, then publish again.' : 'Not live yet.'));
  protected readonly selectedProblems = computed(() => this.stepProblems().get(this.selectedId() ?? '') ?? NO_PROBLEMS);
  protected readonly opening = computed(() => this.flow.isLoading() && !this.definition());
  protected readonly loadFailed = computed(() => this.flow.error() !== undefined);
  protected readonly selectedNode = computed(() => this.nodeById(this.selectedId()));
  protected readonly selectedLine = computed(() => this.lineSelected());

  private timer: ReturnType<typeof setTimeout> | undefined;
  private saving = false;
  private dirty = false;
  private afterSave: (() => void) | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.saveBeforeLeaving());
  }

  protected rename(name: string): void {
    this.name.set(name);
    this.changed();
  }

  protected moveStep(move: NodeMove): void {
    this.edit((definition) => moveNode(definition, move.nodeId, move.position));
  }

  protected drawLine(line: NewLine): void {
    this.edit((definition) => connect(definition, line.from, line.port, line.to));
    this.clearProblems([line.from, line.to]);
  }

  protected dropStep(drop: NodeDrop): void {
    this.addStep(drop.type, drop.position);
  }

  protected addStepInView(type: PaletteType): void {
    const canvas = this.canvas();
    if (!canvas) return;
    this.addStep(type, canvas.visibleCentre());
  }

  protected changeStep(node: FlowNode): void {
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
    this.whenSaved(() => this.sendPublish());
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

  private addStep(type: PaletteType, position: { x: number; y: number }): void {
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
    this.dirty = true;
    this.saveState.set('waiting');
    clearTimeout(this.timer);
    this.timer = setTimeout(() => this.save(), AUTOSAVE_DELAY_MS);
  }

  // One save at a time. Changes made while a save is out are sent when it comes back.
  private save(): void {
    const definition = this.definition();
    if (!definition || this.saving) return;
    this.saving = true;
    this.dirty = false;
    this.saveState.set('saving');
    this.flowsService.save(this.id(), { name: this.name(), definition }).subscribe({ next: () => this.saved(), error: (failure: HttpErrorResponse) => this.saveFailed(failure) });
  }

  private saved(): void {
    this.saving = false;
    this.saveError.set(null);
    if (this.dirty) {
      this.save();
      return;
    }
    this.saveState.set('saved');
    this.runAfterSave();
  }

  // The changes are still only here, so they count as unsaved: the next change, Publish or leaving the page sends them
  // again. A Publish that was waiting for this save is dropped, and the save error says why.
  private saveFailed(failure: HttpErrorResponse): void {
    this.saving = false;
    this.dirty = true;
    this.saveState.set('failed');
    this.saveError.set(explain(failure));
    this.afterSave = undefined;
    this.publishState.set('idle');
  }

  private whenSaved(next: () => void): void {
    clearTimeout(this.timer);
    this.afterSave = next;
    if (this.saving) return;
    if (this.dirty) {
      this.save();
      return;
    }
    this.runAfterSave();
  }

  private runAfterSave(): void {
    const next = this.afterSave;
    this.afterSave = undefined;
    next?.();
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
    this.selectFirstStepWithAProblem(problems);
  }

  private selectFirstStepWithAProblem(problems: FlowProblem[]): void {
    const first = problems.find((problem) => problem.nodeId !== null && this.nodeById(problem.nodeId));
    if (!first) return;
    this.selectedId.set(first.nodeId);
  }

  private clearProblems(stepIds: string[]): void {
    this.problems.update((problems) => withoutProblemsOf(problems, stepIds));
  }

  private saveBeforeLeaving(): void {
    clearTimeout(this.timer);
    if (this.dirty) this.save();
  }

  private nodeById(id: string | null): FlowNode | undefined {
    const definition = this.definition();
    if (!id || !definition) return undefined;
    return findNode(definition, id);
  }

  private lineSelected(): boolean {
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

function explain(failure: HttpErrorResponse): string {
  const detail = (failure.error as ProblemDetail | null)?.detail;
  if (detail) return detail;
  return "Couldn't save your changes just now. Hatch will try again with your next change.";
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

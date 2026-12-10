import { Component, computed, input } from '@angular/core';
import { problemsOfTheBot } from './flow-problems';
import { FlowProblem } from './flow.models';

// The bars under the builder's top bar: a failed save, a failed Publish or Turn off, and what a refused Publish said.
// Problems with a node are marked on its card; only the ones about the bot as a whole are spelled out here.
@Component({
  selector: 'hatch-builder-alerts',
  templateUrl: './builder-alerts.html',
  styleUrl: './builder-alerts.scss',
})
export class BuilderAlerts {
  readonly saveError = input<string | null>(null);
  readonly publishError = input<string | null>(null);
  readonly problems = input<FlowProblem[]>([]);

  protected readonly hasProblems = computed(() => this.problems().length > 0);
  protected readonly botProblems = computed(() => problemsOfTheBot(this.problems()));
  protected readonly problemsTitle = computed(() => problemsTitleOf(this.problems()));
}

function problemsTitleOf(problems: FlowProblem[]): string {
  const marksNodes = problems.some((problem) => problem.nodeId !== null);
  if (marksNodes) return 'Not live yet. Fix the steps marked in red, then publish again.';
  return 'Not live yet.';
}

import { Component, computed, input } from '@angular/core';
import { ChecklistStep } from './activity.models';
import { ChecklistStepView } from './checklist-step';
import { checklistRowsOf } from './progress-display';

// Getting started: the first five things a workspace does, with a bar. Each step still to do links to where it's done.
@Component({
  selector: 'hatch-checklist-panel',
  imports: [ChecklistStepView],
  templateUrl: './checklist-panel.html',
  styleUrl: './checklist-panel.scss',
})
export class ChecklistPanel {
  readonly steps = input.required<ChecklistStep[]>();

  protected readonly rows = computed(() => checklistRowsOf(this.steps()));
  protected readonly doneCount = computed(() => this.steps().filter((step) => step.done).length);
  protected readonly percent = computed(() => Math.round((100 * this.doneCount()) / this.steps().length));
}

import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { ChecklistRow } from './progress-display';

// One step of the checklist: ticked and struck through once done, a link to where it's done until then
@Component({
  selector: 'li[hatch-checklist-step]',
  imports: [RouterLink],
  templateUrl: './checklist-step.html',
  styleUrl: './checklist-step.scss',
  host: { '[class.done]': 'row().done' },
})
export class ChecklistStepView {
  readonly row = input.required<ChecklistRow>();
}

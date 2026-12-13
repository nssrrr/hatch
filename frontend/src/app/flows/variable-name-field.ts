import { Component, computed, input, output } from '@angular/core';
import { isVariableName } from './flow-variables';

// The name a step keeps a value under (Ask question, Set variable, Parse), checked as it's typed, so it doesn't wait for
// Publish. An empty name is left to Publish, which says what to name. Not trimmed: what's in the box is what's saved, so a
// space is flagged rather than hidden.
@Component({
  selector: 'hatch-variable-name-field',
  templateUrl: './variable-name-field.html',
  styleUrl: './variable-name-field.scss',
})
export class VariableNameField {
  readonly label = input.required<string>();
  readonly fieldId = input.required<string>();
  readonly placeholder = input('');
  readonly name = input.required<string>();
  // Shown under the field while the name is fine
  readonly hint = input.required<string>();
  readonly nameChanged = output<string>();

  protected readonly nameIsWrong = computed(() => this.name().length > 0 && !isVariableName(this.name()));
  protected readonly hintId = computed(() => this.fieldId() + '-hint');
}

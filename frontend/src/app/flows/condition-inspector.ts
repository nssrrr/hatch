import { Component, computed, input, output } from '@angular/core';
import { comparesNumbers, comparesWithValue, CONDITION_OPERATORS } from './flow-graph';
import { ConditionNode, ConditionOperator } from './flow.models';

// Edits a Condition node: which kept answer it checks, how, and against what. Yes and no are its two outputs.
@Component({
  selector: 'hatch-condition-inspector',
  templateUrl: './condition-inspector.html',
  styleUrl: './condition-inspector.scss',
})
export class ConditionInspector {
  readonly node = input.required<ConditionNode>();
  // The names the flow keeps answers under (keptVariables in flow-graph.ts)
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<ConditionNode>();

  protected readonly operators = CONDITION_OPERATORS;
  // The node's own answer stays on the list even when no step keeps it any more, so the choice doesn't silently change.
  // Publish then says which step to fix.
  protected readonly answers = computed(() => withCurrent(this.variables(), this.node().variable));
  protected readonly noAnswersYet = computed(() => this.answers().length === 0);
  protected readonly needsValue = computed(() => comparesWithValue(this.node().operator));
  protected readonly numeric = computed(() => comparesNumbers(this.node().operator));
  protected readonly valuePlaceholder = computed(() => (this.numeric() ? '8' : 'yes'));
  // A number pad on phones when the value is a number
  protected readonly inputMode = computed(() => (this.numeric() ? 'decimal' : 'text'));
  protected readonly hint = computed(() => (this.numeric() ? "Uses the first number in the answer, so \"we're 4\" counts as 4. No number goes to no." : "Capital letters and spaces around the answer don't matter."));

  protected setVariable(variable: string): void {
    this.changed.emit({ ...this.node(), variable });
  }

  protected setOperator(operator: string): void {
    this.changed.emit({ ...this.node(), operator: operator as ConditionOperator });
  }

  protected setValue(value: string): void {
    this.changed.emit({ ...this.node(), value });
  }
}

function withCurrent(variables: readonly string[], current: string): readonly string[] {
  if (current.length === 0 || variables.includes(current)) return variables;
  return [...variables, current];
}

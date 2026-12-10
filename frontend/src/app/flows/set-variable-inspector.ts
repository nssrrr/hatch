import { Component, computed, input, output } from '@angular/core';
import { isVariableName } from './flow-graph';
import { MAX_VALUE_LENGTH, SetVariableNode } from './flow.models';
import { MessageTextField } from './message-text-field';

// Edits a Set variable node: the name a value is kept under, and the value, which can use the customer's details and
// other kept values
@Component({
  selector: 'hatch-set-variable-inspector',
  imports: [MessageTextField],
  templateUrl: './set-variable-inspector.html',
  styleUrl: './set-variable-inspector.scss',
})
export class SetVariableInspector {
  readonly node = input.required<SetVariableNode>();
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<SetVariableNode>();

  protected readonly maxLength = MAX_VALUE_LENGTH;
  protected readonly placeholder = 'Hello {{contact.name}}';
  // Said while typing, as in AskQuestionInspector. An empty name is left to Publish's "Name the value".
  protected readonly nameIsWrong = computed(() => this.node().variable.length > 0 && !isVariableName(this.node().variable));

  protected setVariable(variable: string): void {
    this.changed.emit({ ...this.node(), variable });
  }

  protected setValue(value: string): void {
    this.changed.emit({ ...this.node(), value });
  }
}

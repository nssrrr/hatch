import { Component, computed, input, output } from '@angular/core';
import { namesWithCurrent } from './flow-variables';
import { PARSE_KINDS } from './step-choices';
import { ParseKind, ParseNode } from './flow.models';
import { VariableNameField } from './variable-name-field';

// Edits a Parse node: which kept answer it reads, what it looks for, and the name it keeps what it finds under. Found
// and not found are its two outputs.
@Component({
  selector: 'hatch-parse-inspector',
  imports: [VariableNameField],
  templateUrl: './parse-inspector.html',
  styleUrl: './parse-inspector.scss',
})
export class ParseInspector {
  readonly node = input.required<ParseNode>();
  // The names the flow keeps values under (variableNames in flow-variables.ts)
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<ParseNode>();

  protected readonly kinds = PARSE_KINDS;
  protected readonly variableChoices = computed(() => namesWithCurrent(this.variables(), this.node().source));
  protected readonly noVariablesYet = computed(() => this.variableChoices().length === 0);
  protected readonly rules = computed(() => PARSE_KINDS.find((choice) => choice.kind === this.node().kind)?.rules ?? []);

  protected setSource(source: string): void {
    this.changed.emit({ ...this.node(), source });
  }

  protected setKind(kind: string): void {
    this.changed.emit({ ...this.node(), kind: kind as ParseKind });
  }

  protected setVariable(variable: string): void {
    this.changed.emit({ ...this.node(), variable });
  }
}

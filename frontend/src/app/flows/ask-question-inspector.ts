import { Component, input, output } from '@angular/core';
import { AskQuestionNode } from './flow.models';
import { MessageTextField } from './message-text-field';
import { VariableNameField } from './variable-name-field';

// Edits an Ask question node: the question, and the name its answer is kept under
@Component({
  selector: 'hatch-ask-question-inspector',
  imports: [MessageTextField, VariableNameField],
  templateUrl: './ask-question-inspector.html',
  styleUrl: './ask-question-inspector.scss',
})
export class AskQuestionInspector {
  readonly node = input.required<AskQuestionNode>();
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<AskQuestionNode>();

  protected readonly placeholder = 'How many people is the table for?';

  protected setText(text: string): void {
    this.changed.emit({ ...this.node(), text });
  }

  protected setVariable(variable: string): void {
    this.changed.emit({ ...this.node(), variable });
  }
}

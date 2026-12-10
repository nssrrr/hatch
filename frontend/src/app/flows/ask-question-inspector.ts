import { Component, computed, input, output } from '@angular/core';
import { isVariableName } from './flow-graph';
import { AskQuestionNode } from './flow.models';
import { MessageTextField } from './message-text-field';

// Edits an Ask question node: the question, and the name its answer is kept under
@Component({
  selector: 'hatch-ask-question-inspector',
  imports: [MessageTextField],
  templateUrl: './ask-question-inspector.html',
  styleUrl: './ask-question-inspector.scss',
})
export class AskQuestionInspector {
  readonly node = input.required<AskQuestionNode>();
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<AskQuestionNode>();

  protected readonly placeholder = 'How many people is the table for?';
  // Said while typing, so it doesn't wait for Publish. An empty name is left to Publish's "Name the answer".
  protected readonly nameIsWrong = computed(() => this.node().variable.length > 0 && !isVariableName(this.node().variable));

  protected setText(text: string): void {
    this.changed.emit({ ...this.node(), text });
  }

  protected setVariable(variable: string): void {
    this.changed.emit({ ...this.node(), variable });
  }
}

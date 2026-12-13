import { Component, computed, input, output } from '@angular/core';
import { newListChoice } from './flow-graph';
import { ListChoice, ListNode } from './flow.models';
import { MessageTextField } from './message-text-field';
import { VariableNameField } from './variable-name-field';

// WhatsApp's limits for a list, the same as platform-service's FlowChecker
export const MAX_LIST_CHOICES = 10;
export const MAX_LIST_TITLE_LENGTH = 24;
export const MAX_DESCRIPTION_LENGTH = 72;
export const MAX_LIST_BUTTON_LABEL_LENGTH = 20;
const MAX_LIST_TEXT_LENGTH = 1024;

// Edits a List node: the message, the button that opens the list, up to ten choices (each its own way out, with an
// optional description), and an optional name to keep the picked choice's title under
@Component({
  selector: 'hatch-list-inspector',
  imports: [MessageTextField, VariableNameField],
  templateUrl: './list-inspector.html',
  styleUrl: './buttons-inspector.scss',
})
export class ListInspector {
  readonly node = input.required<ListNode>();
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<ListNode>();

  protected readonly maxTitleLength = MAX_LIST_TITLE_LENGTH;
  protected readonly maxDescriptionLength = MAX_DESCRIPTION_LENGTH;
  protected readonly maxLabelLength = MAX_LIST_BUTTON_LABEL_LENGTH;
  protected readonly maxTextLength = MAX_LIST_TEXT_LENGTH;
  protected readonly canAdd = computed(() => this.node().choices.length < MAX_LIST_CHOICES);
  protected readonly canRemove = computed(() => this.node().choices.length > 1);

  protected setText(text: string): void {
    this.changed.emit({ ...this.node(), text });
  }

  protected setButtonLabel(buttonLabel: string): void {
    this.changed.emit({ ...this.node(), buttonLabel });
  }

  protected setChoice(id: string, change: Partial<ListChoice>): void {
    const choices = this.node().choices.map((choice) => (choice.id === id ? { ...choice, ...change } : choice));
    this.changed.emit({ ...this.node(), choices });
  }

  protected addChoice(): void {
    if (!this.canAdd()) return;
    this.changed.emit({ ...this.node(), choices: [...this.node().choices, newListChoice()] });
  }

  protected removeChoice(id: string): void {
    if (!this.canRemove()) return;
    this.changed.emit({ ...this.node(), choices: this.node().choices.filter((choice) => choice.id !== id) });
  }

  protected setVariable(variable: string): void {
    this.changed.emit({ ...this.node(), variable });
  }

  protected removeLabel(choice: ListChoice): string {
    return 'Remove ' + (choice.title || 'this choice');
  }
}

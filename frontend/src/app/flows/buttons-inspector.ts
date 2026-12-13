import { Component, computed, input, output } from '@angular/core';
import { newChoice } from './flow-graph';
import { ButtonsNode, Choice } from './flow.models';
import { MessageTextField } from './message-text-field';
import { VariableNameField } from './variable-name-field';

// WhatsApp's limits for reply buttons, the same as platform-service's FlowChecker
export const MAX_BUTTONS = 3;
export const MAX_BUTTON_TITLE_LENGTH = 20;
export const MAX_BUTTONS_TEXT_LENGTH = 1024;

// Edits a Buttons node: the message, up to three buttons (each its own way out), and an optional name to keep the
// tapped button's title under
@Component({
  selector: 'hatch-buttons-inspector',
  imports: [MessageTextField, VariableNameField],
  templateUrl: './buttons-inspector.html',
  styleUrl: './buttons-inspector.scss',
})
export class ButtonsInspector {
  readonly node = input.required<ButtonsNode>();
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<ButtonsNode>();

  protected readonly maxTitleLength = MAX_BUTTON_TITLE_LENGTH;
  protected readonly maxTextLength = MAX_BUTTONS_TEXT_LENGTH;
  protected readonly canAdd = computed(() => this.node().choices.length < MAX_BUTTONS);
  protected readonly canRemove = computed(() => this.node().choices.length > 1);

  protected setText(text: string): void {
    this.changed.emit({ ...this.node(), text });
  }

  protected setTitle(id: string, title: string): void {
    const choices = this.node().choices.map((choice) => (choice.id === id ? { ...choice, title } : choice));
    this.changed.emit({ ...this.node(), choices });
  }

  protected addChoice(): void {
    if (!this.canAdd()) return;
    this.changed.emit({ ...this.node(), choices: [...this.node().choices, newChoice()] });
  }

  protected removeChoice(id: string): void {
    if (!this.canRemove()) return;
    this.changed.emit({ ...this.node(), choices: this.node().choices.filter((choice) => choice.id !== id) });
  }

  protected setVariable(variable: string): void {
    this.changed.emit({ ...this.node(), variable });
  }

  protected removeLabel(choice: Choice): string {
    return 'Remove ' + (choice.title || 'this button');
  }
}

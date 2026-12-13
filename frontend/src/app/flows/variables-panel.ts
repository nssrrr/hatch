import { Component, computed, inject, input } from '@angular/core';
import { FlowVariable, KeepingStep } from './flow-variables';
import { TextInsertion } from './text-insertion';

interface PanelItem {
  token: string;
  label: string;
  source: string;
  fromCustomer: boolean;
}

const CUSTOMER_ITEMS: PanelItem[] = [
  { token: '{{contact.name}}', label: "Customer's name", source: 'From their WhatsApp profile', fromCustomer: true },
  { token: '{{contact.phone}}', label: "Customer's number", source: 'From WhatsApp', fromCustomer: true },
];

// How long a question's text can be before the panel cuts it short
const MAX_SOURCE_TEXT = 28;

// Everything a message can use, in one place: the customer's details, then each value the bot keeps with the steps that
// set it. Clicking one puts it at the cursor in the text the inspector shows (TextInsertion).
@Component({
  selector: 'hatch-variables-panel',
  templateUrl: './variables-panel.html',
  styleUrl: './variables-panel.scss',
})
export class VariablesPanel {
  // variablesOf in flow-variables.ts
  readonly variables = input.required<readonly FlowVariable[]>();

  protected readonly insertion = inject(TextInsertion);
  protected readonly items = computed(() => [...CUSTOMER_ITEMS, ...this.variables().map(variableItem)]);
  protected readonly noVariables = computed(() => this.variables().length === 0);
  protected readonly hint = computed(() => (this.insertion.canInsert() ? 'Click one to put it where the cursor is.' : 'Pick a message or a question, then click one to put it in.'));

  // The click puts the token in, so the press mustn't take the focus from the text (009, Bugs fixed)
  protected keepFocusInText(event: MouseEvent): void {
    event.preventDefault();
  }
}

function variableItem(variable: FlowVariable): PanelItem {
  return { token: '{{vars.' + variable.name + '}}', label: variable.name, source: 'Set by ' + variable.setBy.map(describe).join(', '), fromCustomer: false };
}

function describe(step: KeepingStep): string {
  if (step.type === 'setVariable') return 'Set variable';
  if (step.type === 'parse') return 'Parse';
  if (step.type === 'buttons') return 'Buttons';
  if (step.type === 'list') return 'List';
  if (step.type === 'sendTemplate') return 'Send template';
  if (step.type === 'webhook') return 'Webhook';
  const text = step.text.trim();
  if (text.length === 0) return 'Ask question';
  if (text.length <= MAX_SOURCE_TEXT) return text;
  return text.slice(0, MAX_SOURCE_TEXT).trimEnd() + '…';
}

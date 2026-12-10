import { Component, computed, inject, input } from '@angular/core';
import { KeptValue } from './flow-graph';
import { AskQuestionNode, SetVariableNode } from './flow.models';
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
  // keptValues in flow-graph.ts
  readonly values = input.required<readonly KeptValue[]>();

  protected readonly insertion = inject(TextInsertion);
  protected readonly items = computed(() => [...CUSTOMER_ITEMS, ...this.values().map(keptItem)]);
  protected readonly noValues = computed(() => this.values().length === 0);
  protected readonly hint = computed(() => (this.insertion.canInsert() ? 'Click one to put it where the cursor is.' : 'Pick a message or a question, then click one to put it in.'));

  // The click puts the token in, so the press mustn't take the focus from the text (009, Bugs fixed)
  protected keepFocusInText(event: MouseEvent): void {
    event.preventDefault();
  }
}

function keptItem(value: KeptValue): PanelItem {
  return { token: '{{vars.' + value.name + '}}', label: value.name, source: 'Set by ' + value.setBy.map(describe).join(', '), fromCustomer: false };
}

function describe(step: AskQuestionNode | SetVariableNode): string {
  if (step.type === 'setVariable') return 'Set variable';
  const text = step.text.trim();
  if (text.length === 0) return 'Ask question';
  if (text.length <= MAX_SOURCE_TEXT) return text;
  return text.slice(0, MAX_SOURCE_TEXT).trimEnd() + '…';
}

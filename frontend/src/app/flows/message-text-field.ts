import { Component, computed, DestroyRef, ElementRef, inject, input, output, viewChild } from '@angular/core';
import { MAX_MESSAGE_LENGTH } from './flow.models';
import { InsertToken, TextInsertion } from './text-insertion';

interface Insertable {
  token: string;
  label: string;
}

const CONTACT_INSERTABLES: Insertable[] = [
  { token: '{{contact.name}}', label: "Customer's name" },
  { token: '{{contact.phone}}', label: "Customer's number" },
];

// A text the bot sends (a message, a question), with buttons that put the customer's details and the bot's kept answers
// in it, and a character count. Used by every inspector whose node sends text. While it's on screen, the variables panel
// inserts into it too (TextInsertion; optional, so the field works outside the builder page): the newest field on screen,
// or the one last focused when there are several, as for a template's values.
@Component({
  selector: 'hatch-message-text-field',
  templateUrl: './message-text-field.html',
  styleUrl: './message-text-field.scss',
})
export class MessageTextField {
  readonly label = input.required<string>();
  readonly fieldId = input.required<string>();
  readonly placeholder = input('');
  readonly text = input.required<string>();
  // The names the flow keeps answers under (variableNames in flow-variables.ts)
  readonly variables = input<readonly string[]>([]);
  // A Set variable's value is shorter than a message
  readonly maxLength = input(MAX_MESSAGE_LENGTH);
  // A template's value is one line or two, a message several
  readonly rows = input(7);
  readonly textChanged = output<string>();

  protected readonly insertables = computed(() => [...CONTACT_INSERTABLES, ...this.variables().map(variableInsertable)]);

  private readonly textBox = viewChild.required<ElementRef<HTMLTextAreaElement>>('textBox');

  private readonly insertion = inject(TextInsertion, { optional: true });
  private readonly insertHere: InsertToken = (token) => this.insert(this.textBox().nativeElement, token);

  constructor() {
    this.insertion?.register(this.insertHere);
    inject(DestroyRef).onDestroy(() => this.insertion?.release(this.insertHere));
  }

  protected takeInsertions(): void {
    this.insertion?.register(this.insertHere);
  }

  // The insert buttons never take the focus, so the cursor stays in the text (009, Bugs fixed)
  protected keepFocusInText(event: MouseEvent): void {
    event.preventDefault();
  }

  // Puts the token where the cursor is (or over the selected text) straight away, in the text box itself, and leaves the
  // cursor just after it. Waiting for the next render to show it would lose whatever is typed in between.
  protected insert(textarea: HTMLTextAreaElement, token: string): void {
    textarea.setRangeText(token, textarea.selectionStart, textarea.selectionEnd, 'end');
    textarea.focus();
    this.textChanged.emit(textarea.value);
  }
}

function variableInsertable(name: string): Insertable {
  return { token: '{{vars.' + name + '}}', label: name };
}

import { Component, input, output } from '@angular/core';
import { MAX_MESSAGE_LENGTH, SendMessageNode } from './flow.models';

interface Insertable {
  token: string;
  label: string;
}

const INSERTABLES: Insertable[] = [
  { token: '{{contact.name}}', label: "Customer's name" },
  { token: '{{contact.phone}}', label: "Customer's number" },
];

// Edits a Send message node: its text, with buttons that put the customer's details in it
@Component({
  selector: 'hatch-send-message-inspector',
  templateUrl: './send-message-inspector.html',
  styleUrl: './send-message-inspector.scss',
})
export class SendMessageInspector {
  readonly node = input.required<SendMessageNode>();
  readonly changed = output<SendMessageNode>();

  protected readonly maxLength = MAX_MESSAGE_LENGTH;
  protected readonly messagePlaceholder = 'Hi {{contact.name}}! Thanks for writing to us.';
  protected readonly insertables = INSERTABLES;

  protected setText(text: string): void {
    this.changed.emit({ ...this.node(), text });
  }

  // The insert buttons never take the focus, so the cursor stays in the message (009, Bugs fixed)
  protected keepFocusInMessage(event: MouseEvent): void {
    event.preventDefault();
  }

  // Puts the token where the cursor is (or over the selected text) straight away, in the text box itself, and leaves the
  // cursor just after it. Waiting for the next render to show it would lose whatever is typed in between.
  protected insert(textarea: HTMLTextAreaElement, token: string): void {
    textarea.setRangeText(token, textarea.selectionStart, textarea.selectionEnd, 'end');
    textarea.focus();
    this.changed.emit({ ...this.node(), text: textarea.value });
  }
}

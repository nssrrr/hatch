import { Component, input, output } from '@angular/core';
import { MessageTextField } from './message-text-field';
import { SendMessageNode } from './flow.models';

// Edits a Send message node: its text
@Component({
  selector: 'hatch-send-message-inspector',
  imports: [MessageTextField],
  templateUrl: './send-message-inspector.html',
  styleUrl: './send-message-inspector.scss',
})
export class SendMessageInspector {
  readonly node = input.required<SendMessageNode>();
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<SendMessageNode>();

  protected readonly placeholder = 'Hi {{contact.name}}! Thanks for writing to us.';

  protected setText(text: string): void {
    this.changed.emit({ ...this.node(), text });
  }
}

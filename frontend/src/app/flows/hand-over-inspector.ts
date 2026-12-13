import { Component, input, output } from '@angular/core';
import { HandOverNode, MAX_NOTE_LENGTH } from './flow.models';
import { MessageTextField } from './message-text-field';

// Edits a Hand over node: the note the team sees in the inbox, which can use the customer's details and kept values
@Component({
  selector: 'hatch-hand-over-inspector',
  imports: [MessageTextField],
  templateUrl: './hand-over-inspector.html',
  styleUrl: './hand-over-inspector.scss',
})
export class HandOverInspector {
  readonly node = input.required<HandOverNode>();
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<HandOverNode>();

  protected readonly maxLength = MAX_NOTE_LENGTH;
  protected readonly placeholder = 'Wants to change an order';

  protected setNote(note: string): void {
    this.changed.emit({ ...this.node(), note });
  }
}

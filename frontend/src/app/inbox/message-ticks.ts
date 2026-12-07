import { Component, computed, input } from '@angular/core';
import { MessageStatus } from './inbox.models';

const LABELS: Record<MessageStatus, string> = {
  SENDING: 'Sending',
  SENT: 'Sent',
  DELIVERED: 'Delivered',
  READ: 'Read',
  FAILED: 'Not sent',
};

// Where a reply is, the way messaging apps show it: a clock while sending, then one tick, two ticks, and two coloured
// ticks once the customer read it. A failed reply gets a warning sign.
@Component({
  selector: 'hatch-message-ticks',
  templateUrl: './message-ticks.html',
  styleUrl: './message-ticks.scss',
  host: { role: 'img', '[attr.aria-label]': 'label()', '[attr.title]': 'label()', '[class]': 'statusClass()' },
})
export class MessageTicks {
  readonly status = input.required<MessageStatus>();

  protected readonly label = computed(() => LABELS[this.status()]);
  protected readonly statusClass = computed(() => `is-${this.status().toLowerCase()}`);
}

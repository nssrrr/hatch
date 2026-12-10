import { Component, computed, input } from '@angular/core';
import { SendMessageNode } from './flow.models';

// What a Send message card shows under its title: the message, shaped like the bubble the customer gets
@Component({
  selector: 'hatch-send-message-card-body',
  templateUrl: './send-message-card-body.html',
  styleUrl: './send-message-card-body.scss',
})
export class SendMessageCardBody {
  readonly node = input.required<SendMessageNode>();

  protected readonly hasText = computed(() => this.node().text.length > 0);
}

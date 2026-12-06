import { DatePipe } from '@angular/common';
import { afterRenderEffect, Component, computed, ElementRef, input, output, viewChild } from '@angular/core';
import { ContactAvatar } from './contact-avatar';
import { contactLabel, isSupported, nonTextLabel } from './inbox-display';
import { Conversation, InboxMessage } from './inbox.models';

// A day divider or a message, in the order the chat shows them
type ChatItem = { kind: 'day'; key: string; day: string } | { kind: 'message'; key: string; message: InboxMessage };

// One open chat. Presentational: the inbox page loads and refreshes the messages.
@Component({
  selector: 'hatch-chat-view',
  imports: [ContactAvatar, DatePipe],
  templateUrl: './chat-view.html',
  styleUrl: './chat-view.scss',
})
export class ChatView {
  readonly conversation = input.required<Conversation>();
  readonly messages = input.required<InboxMessage[]>();
  readonly back = output<void>();

  private readonly scroller = viewChild.required<ElementRef<HTMLElement>>('scroller');
  // Polling hands over a new array every few seconds; only a new last message should scroll the chat down
  private readonly lastMessageId = computed(() => this.messages().at(-1)?.id);

  protected readonly label = computed(() => contactLabel(this.conversation()));
  protected readonly items = computed(() => withDayDividers(this.messages()));

  protected readonly isSupported = isSupported;
  protected readonly nonTextLabel = nonTextLabel;

  constructor() {
    afterRenderEffect(() => {
      this.lastMessageId();
      const element = this.scroller().nativeElement;
      element.scrollTop = element.scrollHeight;
    });
  }
}

function withDayDividers(messages: InboxMessage[]): ChatItem[] {
  const items: ChatItem[] = [];
  let previousDay = '';
  for (const message of messages) {
    const day = new Date(message.sentAt).toDateString();
    if (day !== previousDay) items.push({ kind: 'day', key: `day-${day}`, day: message.sentAt });
    previousDay = day;
    items.push({ kind: 'message', key: message.id, message });
  }
  return items;
}

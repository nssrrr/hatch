import { DatePipe } from '@angular/common';
import { Component, computed, input } from '@angular/core';
import { Mascot } from '../shared/mascot/mascot';
import { isSupported, nonTextLabel, senderLabel } from './inbox-display';
import { InboxMessage } from './inbox.models';
import { MessageTicks } from './message-ticks';

// One message in an open chat. Its host is the chat list's <li>, so the chat stays a plain list. The body is the text,
// or what kind of message it is when we can't show it yet.
@Component({
  selector: 'li[hatch-chat-bubble]',
  imports: [DatePipe, Mascot, MessageTicks],
  templateUrl: './chat-bubble.html',
  styleUrl: './chat-bubble.scss',
  host: { class: 'bubble', '[class.is-outgoing]': 'outgoing()', '[class.is-bot]': 'bot()', '[class.is-failed]': 'failed()' },
})
export class ChatBubble {
  readonly message = input.required<InboxMessage>();

  protected readonly outgoing = computed(() => this.message().direction === 'OUTGOING');
  protected readonly bot = computed(() => this.message().sender === 'BOT');
  protected readonly failed = computed(() => Boolean(this.message().failureReason));
  protected readonly sender = computed(() => senderLabel(this.message()));
  protected readonly unsupported = computed(() => !isSupported(this.message()));
  protected readonly body = computed(() => bodyOf(this.message()));
}

function bodyOf(message: InboxMessage): string {
  if (isSupported(message)) return message.text ?? '';
  return `${nonTextLabel(message)} · not supported yet`;
}

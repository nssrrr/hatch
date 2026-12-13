import { DatePipe } from '@angular/common';
import { Component, computed, input } from '@angular/core';
import { Mascot } from '../shared/mascot/mascot';
import { fixedHeaderText, mediaLabel, PreviewButton, previewButton } from '../templates/template-display';
import { Template } from '../templates/templates.models';
import { isSupported, nonTextLabel, senderLabel } from './inbox-display';
import { InboxMessage } from './inbox.models';
import { MessageTicks } from './message-ticks';

// One message in an open chat. Its host is the chat list's <li>, so the chat stays a plain list. The body is the text,
// or what kind of message it is when we can't show it yet. A template the business sent shows like the customer sees it,
// with its header, footer and buttons, while its template is still synced; a bot's buttons show under its message; a
// button the customer tapped says so.
@Component({
  selector: 'li[hatch-chat-bubble]',
  imports: [DatePipe, Mascot, MessageTicks],
  templateUrl: './chat-bubble.html',
  styleUrl: './chat-bubble.scss',
  host: { class: 'bubble', '[class.is-outgoing]': 'outgoing()', '[class.is-bot]': 'bot()', '[class.is-failed]': 'failed()' },
})
export class ChatBubble {
  readonly message = input.required<InboxMessage>();
  readonly template = input<Template | null>(null);

  protected readonly outgoing = computed(() => this.message().direction === 'OUTGOING');
  protected readonly bot = computed(() => this.message().sender === 'BOT');
  protected readonly failed = computed(() => Boolean(this.message().failureReason));
  protected readonly sender = computed(() => senderLabel(this.message()));
  protected readonly unsupported = computed(() => !isSupported(this.message()));
  protected readonly body = computed(() => bodyOf(this.message()));
  protected readonly tapLabel = computed(() => tapLabelOf(this.message()));
  private readonly templateHeader = computed(() => this.template()?.header ?? null);
  protected readonly media = computed(() => mediaLabel(this.templateHeader()));
  protected readonly header = computed(() => fixedHeaderText(this.templateHeader()));
  protected readonly footer = computed(() => this.template()?.footer ?? null);
  protected readonly buttons = computed(() => buttonsOf(this.message(), this.template()));
}

// What the customer tapped: a quick reply under a template, or one of a bot's buttons or list choices
const TAP_LABELS: Record<string, string> = { button: '↩ Quick reply', interactive: '↩ Tapped a choice' };

function tapLabelOf(message: InboxMessage): string | null {
  if (message.direction !== 'INCOMING') return null;
  return TAP_LABELS[message.type] ?? null;
}

function buttonsOf(message: InboxMessage, template: Template | null): PreviewButton[] {
  if (message.choices) return message.choices.map(choiceButton);
  return (template?.buttons ?? []).map(previewButton);
}

function choiceButton(title: string): PreviewButton {
  return previewButton({ type: 'QUICK_REPLY', text: title, url: null, phoneNumber: null });
}

function bodyOf(message: InboxMessage): string {
  if (isSupported(message)) return message.text ?? '';
  return `${nonTextLabel(message)} · not supported yet`;
}

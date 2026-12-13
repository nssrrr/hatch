import { DatePipe } from '@angular/common';
import { afterRenderEffect, Component, computed, ElementRef, input, linkedSignal, output, viewChild } from '@angular/core';
import { ChatBubble } from './chat-bubble';
import { Composer } from './composer';
import { ContactAvatar } from './contact-avatar';
import { contactLabel, contactNumber, teamBannerOf } from './inbox-display';
import { Conversation, InboxMessage, TemplateMessage } from './inbox.models';
import { TemplatePicker } from './template-picker';
import { Template } from '../templates/templates.models';

// A day divider or a message, in the order the chat shows them
type ChatItem = { kind: 'day'; key: string; date: string } | { kind: 'message'; key: string; message: InboxMessage };

// One open chat. Presentational: the inbox page loads and refreshes the messages, and sends the replies.
@Component({
  selector: 'hatch-chat-view',
  imports: [ChatBubble, Composer, ContactAvatar, DatePipe, TemplatePicker],
  templateUrl: './chat-view.html',
  styleUrl: './chat-view.scss',
})
export class ChatView {
  readonly conversation = input.required<Conversation>();
  readonly messages = input.required<InboxMessage[]>();
  // The page's clock, for the reply window's countdown
  readonly now = input.required<number>();
  // The templates of this chat number's business account, for the picker and for showing sent ones in full
  readonly templates = input.required<Template[]>();
  // There may be messages before the first one shown; scrolling to the top asks for them
  readonly hasOlder = input(false);
  readonly loadingOlder = input(false);
  readonly loadOlder = output<void>();
  readonly back = output<void>();
  readonly reply = output<string>();
  readonly sendTemplate = output<TemplateMessage>();
  readonly takeOver = output<void>();
  readonly handBack = output<void>();

  private readonly scroller = viewChild.required<ElementRef<HTMLElement>>('scroller');
  private readonly olderMarker = viewChild<ElementRef<HTMLElement>>('olderMarker');
  // Reloads hand over a new array; only a new first or last message moves the scroll position
  private readonly ends = computed<ChatEnds>(() => ({ first: this.messages().at(0)?.id, last: this.messages().at(-1)?.id }), { equal: sameEnds });
  private shownEnds: ChatEnds = { first: undefined, last: undefined };
  // Kept on every scroll, because it's what stays the same when older messages are added above
  private distanceFromBottom = 0;

  protected readonly label = computed(() => contactLabel(this.conversation()));
  protected readonly number = computed(() => contactNumber(this.conversation()));
  protected readonly items = computed(() => withDayDividers(this.messages()));
  protected readonly teamBanner = computed(() => teamBannerOf(this.conversation(), this.now()));
  // The template picker takes the composer's place. Opening another chat closes it.
  protected readonly picking = linkedSignal({ source: () => this.conversation().id, computation: () => false });

  constructor() {
    afterRenderEffect(() => this.keepScrollPlace(this.ends()));
    // A new marker each time, so a marker that's still on screen after a page arrives asks again
    afterRenderEffect((onCleanup) => {
      const marker = this.olderMarker()?.nativeElement;
      if (!marker) return;
      const observer = new IntersectionObserver((entries) => this.markerMoved(entries), { root: this.scroller().nativeElement });
      observer.observe(marker);
      onCleanup(() => observer.disconnect());
    });
  }

  protected scrolled(): void {
    const element = this.scroller().nativeElement;
    this.distanceFromBottom = element.scrollHeight - element.scrollTop;
  }

  protected templateOf(message: InboxMessage): Template | null {
    if (message.type !== 'template') return null;
    return this.templates().find((template) => template.name === message.templateName && template.language === message.templateLanguage) ?? null;
  }

  protected templateChosen(template: TemplateMessage): void {
    this.picking.set(false);
    this.sendTemplate.emit(template);
  }

  // A new last message (or another chat) goes to the bottom. Older messages added above keep what the agent was reading in place.
  private keepScrollPlace(ends: ChatEnds): void {
    const element = this.scroller().nativeElement;
    const lastChanged = ends.last !== this.shownEnds.last;
    this.shownEnds = ends;
    if (lastChanged) {
      element.scrollTop = element.scrollHeight;
      return;
    }
    element.scrollTop = element.scrollHeight - this.distanceFromBottom;
  }

  private markerMoved(entries: IntersectionObserverEntry[]): void {
    if (!entries.some((entry) => entry.isIntersecting)) return;
    this.loadOlder.emit();
  }
}

interface ChatEnds {
  first: string | undefined;
  last: string | undefined;
}

function sameEnds(a: ChatEnds, b: ChatEnds): boolean {
  return a.first === b.first && a.last === b.last;
}

function withDayDividers(messages: InboxMessage[]): ChatItem[] {
  const items: ChatItem[] = [];
  let previousDay = '';
  for (const message of messages) {
    const day = new Date(message.sentAt).toDateString();
    if (day !== previousDay) items.push({ kind: 'day', key: `day-${day}`, date: message.sentAt });
    previousDay = day;
    items.push({ kind: 'message', key: message.id, message });
  }
  return items;
}

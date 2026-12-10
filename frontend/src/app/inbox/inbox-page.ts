import { HttpErrorResponse, HttpResourceRef } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, linkedSignal, signal, Signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { AuthService } from '../auth/auth.service';
import { InboxChange, LiveUpdates } from '../live/live-updates';
import { Mascot } from '../shared/mascot/mascot';
import { ProblemDetail } from '../shared/problem-detail';
import { ChatView } from './chat-view';
import { ContactAvatar } from './contact-avatar';
import { contactLabel, previewOf, timeAgo } from './inbox-display';
import { Conversation, InboxMessage } from './inbox.models';
import { InboxService } from './inbox.service';

// "5 min ago" and the reply countdown move on with the clock; everything else waits for the socket to say what changed
export const CLOCK_TICK_MS = 60_000;

const UNREACHABLE = 'Hatch couldn’t be reached. Check your connection and send it again.';

// A reply shown straight away, before the chat's messages include it. One that couldn't be sent stays, saying why.
interface PendingReply {
  conversationId: string;
  message: InboxMessage;
}

@Component({
  selector: 'hatch-inbox-page',
  imports: [ChatView, ContactAvatar, Mascot, RouterLink],
  templateUrl: './inbox-page.html',
  styleUrl: './inbox-page.scss',
})
export class InboxPage {
  private readonly inbox = inject(InboxService);
  private readonly auth = inject(AuthService);
  private readonly live = inject(LiveUpdates);
  private readonly selectedId = signal<string | null>(null);
  protected readonly now = signal(Date.now());
  private readonly pendingReplies = signal<PendingReply[]>([]);

  protected readonly conversations = this.inbox.conversations();
  protected readonly conversationList = keepLastValue(this.conversations);
  // Looked up in the current list, so switching workspace closes a chat from the old one
  protected readonly selected = computed(() => this.conversationList().find((conversation) => conversation.id === this.selectedId()));
  private readonly selectedConversationId = computed(() => this.selected()?.id);

  protected readonly messages = this.inbox.messages(this.selectedConversationId);
  protected readonly messageList = keepLastValue(this.messages);
  protected readonly shownMessages = computed(() => withPendingReplies(this.messageList(), this.pendingReplies(), this.selectedConversationId()));

  protected readonly isEmpty = computed(() => this.conversations.status() === 'resolved' && this.conversationList().length === 0);
  protected readonly refreshFailed = computed(() => this.conversations.status() === 'error' || this.messages.status() === 'error');

  protected readonly contactLabel = contactLabel;
  protected readonly previewOf = previewOf;

  constructor() {
    const clock = setInterval(() => this.now.set(Date.now()), CLOCK_TICK_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(clock));
    this.live.inboxChanges().pipe(takeUntilDestroyed()).subscribe((change) => this.changed(change));
  }

  protected isSelected(conversation: Conversation): boolean {
    return conversation.id === this.selected()?.id;
  }

  protected open(conversation: Conversation): void {
    this.selectedId.set(conversation.id);
  }

  protected close(): void {
    this.selectedId.set(null);
  }

  protected sentAgo(conversation: Conversation): string {
    return timeAgo(conversation.lastMessage.sentAt, this.now());
  }

  protected reply(conversation: Conversation, text: string): void {
    const message = sendingReply(text, this.auth.user()?.name ?? null);
    this.pendingReplies.update((pending) => [...pending, { conversationId: conversation.id, message }]);
    this.inbox.reply(conversation.id, { id: message.id, text }).subscribe({ next: () => this.replied(), error: (failure: HttpErrorResponse) => this.replyFailed(message.id, failure) });
  }

  // The stored reply replaces the pending one as soon as the chat reloads: same ID, so the bubble stays where it is
  private replied(): void {
    this.conversations.reload();
    this.messages.reload();
  }

  private replyFailed(messageId: string, failure: HttpErrorResponse): void {
    const reason = (failure.error as ProblemDetail | null)?.detail ?? UNREACHABLE;
    this.pendingReplies.update((pending) => pending.map((reply) => failedIfSame(reply, messageId, reason)));
  }

  // Any change can reorder the list, which shows each chat's newest message. The open chat only reloads for its own
  // changes, or to catch up after the socket was closed.
  private changed(change: InboxChange): void {
    this.now.set(Date.now());
    this.conversations.reload();
    if (change.kind === 'conversation' && change.conversationId !== this.selectedConversationId()) return;
    this.messages.reload();
  }
}

// A failed refresh keeps the last list on screen instead of emptying it
function keepLastValue<T>(resource: HttpResourceRef<T[]>): Signal<T[]> {
  return linkedSignal<T[] | undefined, T[]>({ source: () => (resource.hasValue() ? resource.value() : undefined), computation: (latest, previous) => latest ?? previous?.value ?? [] });
}

// The browser picks the ID: the server stores the reply under it, so a retried request can't send it twice
function sendingReply(text: string, sentByName: string | null): InboxMessage {
  return { id: crypto.randomUUID(), direction: 'OUTGOING', type: 'text', text, sentAt: new Date().toISOString(), status: 'SENDING', failureReason: null, sender: 'AGENT', sentByName };
}

function failedIfSame(reply: PendingReply, messageId: string, reason: string): PendingReply {
  if (reply.message.id !== messageId) return reply;
  return { ...reply, message: { ...reply.message, status: 'FAILED', failureReason: reason } };
}

// Replies the chat's messages don't include yet go at the end, where they were sent
function withPendingReplies(messages: InboxMessage[], pending: PendingReply[], conversationId: string | undefined): InboxMessage[] {
  const stored = new Set(messages.map((message) => message.id));
  const waiting = pending.filter((reply) => reply.conversationId === conversationId && !stored.has(reply.message.id));
  return [...messages, ...waiting.map((reply) => reply.message)];
}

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
import { Conversation, InboxMessage, TemplateMessage } from './inbox.models';
import { InboxService, MESSAGES_PAGE_SIZE } from './inbox.service';
import { WhatsAppAccount } from '../settings/whatsapp-account.models';
import { WhatsAppAccountsService } from '../settings/whatsapp-accounts.service';
import { Template } from '../templates/templates.models';
import { TemplatesService } from '../templates/templates.service';

// "5 min ago" and the reply countdown move on with the clock; everything else waits for the socket to say what changed
export const CLOCK_TICK_MS = 60_000;

const UNREACHABLE = 'Hatch couldn’t be reached. Check your connection and send it again.';

// A reply or template shown straight away, before the chat's messages include it. One that couldn't be sent stays, saying why.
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
  protected readonly teamChangeFailed = signal(false);

  protected readonly conversations = this.inbox.conversations();
  protected readonly conversationList = keepLastValue(this.conversations);
  // Looked up in the current list, so switching workspace closes a chat from the old one
  protected readonly selected = computed(() => this.conversationList().find((conversation) => conversation.id === this.selectedId()));
  private readonly selectedConversationId = computed(() => this.selected()?.id);

  protected readonly messages = this.inbox.messages(this.selectedConversationId);
  // Loaded once with the page: a chat sends its number's business account's templates, and shows those it sent in full
  private readonly templates = inject(TemplatesService).templates();
  private readonly accounts = inject(WhatsAppAccountsService).connectedAccounts();
  protected readonly selectedTemplates = computed(() => templatesOfNumber(this.templates.value(), this.accounts.value(), this.selected()?.phoneNumberId));
  private readonly newestPage = keepLastValue(this.messages);
  // Every message this chat has loaded, oldest first: the older pages scrolling up brought in, then the newest page.
  // Each reload of the newest page replaces its part, so a status change still moves the ticks.
  protected readonly messageList = linkedSignal<LoadedPage, InboxMessage[]>({ source: () => ({ conversationId: this.selectedConversationId(), messages: this.newestPage() }), computation: (newest, previous) => withNewestPage(newest, previous) });
  private readonly reachedStart = linkedSignal({ source: this.selectedConversationId, computation: () => false });
  protected readonly loadingOlder = linkedSignal({ source: this.selectedConversationId, computation: () => false });
  private readonly olderFailed = linkedSignal({ source: this.selectedConversationId, computation: () => false });
  // A full newest page means there may be more before it
  protected readonly hasOlder = computed(() => !this.reachedStart() && this.newestPage().length >= MESSAGES_PAGE_SIZE);
  protected readonly shownMessages = computed(() => withPendingReplies(this.messageList(), this.pendingReplies(), this.selectedConversationId()));

  protected readonly isEmpty = computed(() => this.conversations.status() === 'resolved' && this.conversationList().length === 0);
  protected readonly refreshFailed = computed(() => this.conversations.status() === 'error' || this.messages.status() === 'error' || this.olderFailed());

  protected readonly contactLabel = contactLabel;
  protected readonly previewOf = previewOf;

  constructor() {
    const clock = setInterval(() => this.now.set(Date.now()), CLOCK_TICK_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(clock));
    this.live.inboxChanges().pipe(takeUntilDestroyed()).subscribe((change) => this.changed(change));
  }

  protected isHandledByTeam(conversation: Conversation): boolean {
    return conversation.handledBy === 'TEAM';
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
    const message = sendingMessage('text', text, this.auth.user()?.name ?? null, null);
    this.pendingReplies.update((pending) => [...pending, { conversationId: conversation.id, message }]);
    this.inbox.reply(conversation.id, { id: message.id, text }).subscribe({ next: () => this.replied(), error: (failure: HttpErrorResponse) => this.replyFailed(message.id, failure) });
  }

  protected sendTemplate(conversation: Conversation, template: TemplateMessage): void {
    const message = sendingMessage('template', template.text, this.auth.user()?.name ?? null, template);
    this.pendingReplies.update((pending) => [...pending, { conversationId: conversation.id, message }]);
    this.inbox.sendTemplate(conversation.id, { id: message.id, ...template }).subscribe({ next: () => this.replied(), error: (failure: HttpErrorResponse) => this.replyFailed(message.id, failure) });
  }

  protected loadOlder(conversation: Conversation): void {
    const oldest = this.messageList()[0];
    if (!oldest || this.loadingOlder() || !this.hasOlder()) return;
    this.loadingOlder.set(true);
    this.olderFailed.set(false);
    this.inbox.olderMessages(conversation.id, oldest.id).subscribe({ next: (page) => this.olderLoaded(conversation.id, page), error: () => this.olderLoadFailed(conversation.id) });
  }

  protected takeOver(conversation: Conversation): void {
    this.teamChangeFailed.set(false);
    this.inbox.takeOver(conversation.id).subscribe({ next: () => this.conversations.reload(), error: () => this.teamChangeFailed.set(true) });
  }

  protected handBack(conversation: Conversation): void {
    this.teamChangeFailed.set(false);
    this.inbox.handBack(conversation.id).subscribe({ next: () => this.conversations.reload(), error: () => this.teamChangeFailed.set(true) });
  }

  // The stored reply replaces the pending one as soon as the chat reloads: same ID, so the bubble stays where it is
  private replied(): void {
    this.conversations.reload();
    this.messages.reload();
  }

  // The agent may have opened another chat while the page was on its way
  private olderLoaded(conversationId: string, page: InboxMessage[]): void {
    if (conversationId !== this.selectedConversationId()) return;
    this.loadingOlder.set(false);
    if (page.length < MESSAGES_PAGE_SIZE) this.reachedStart.set(true);
    this.messageList.update((loaded) => withOlderPage(page, loaded));
  }

  private olderLoadFailed(conversationId: string): void {
    if (conversationId !== this.selectedConversationId()) return;
    this.loadingOlder.set(false);
    this.olderFailed.set(true);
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

interface LoadedPage {
  conversationId: string | undefined;
  messages: InboxMessage[];
}

// The newest page is the chat's last messages, so anything loaded that isn't in it is older and stays in front of it.
// Another chat starts again from its own newest page.
function withNewestPage(newest: LoadedPage, previous: { source: LoadedPage; value: InboxMessage[] } | undefined): InboxMessage[] {
  if (!previous || previous.source.conversationId !== newest.conversationId) return newest.messages;
  const inNewest = new Set(newest.messages.map((message) => message.id));
  const older = previous.value.filter((message) => !inNewest.has(message.id));
  return [...older, ...newest.messages];
}

function withOlderPage(page: InboxMessage[], loaded: InboxMessage[]): InboxMessage[] {
  const known = new Set(loaded.map((message) => message.id));
  return [...page.filter((message) => !known.has(message.id)), ...loaded];
}

// A failed refresh keeps the last list on screen instead of emptying it
function keepLastValue<T>(resource: HttpResourceRef<T[]>): Signal<T[]> {
  return linkedSignal<T[] | undefined, T[]>({ source: () => (resource.hasValue() ? resource.value() : undefined), computation: (latest, previous) => latest ?? previous?.value ?? [] });
}

function templatesOfNumber(templates: Template[], accounts: WhatsAppAccount[], phoneNumberId: string | undefined): Template[] {
  const wabaId = accounts.find((account) => account.phoneNumberId === phoneNumberId)?.wabaId;
  if (!wabaId) return [];
  return templates.filter((template) => template.wabaId === wabaId);
}

// The browser picks the ID: the server stores the message under it, so a retried request can't send it twice
function sendingMessage(type: string, text: string, sentByName: string | null, template: TemplateMessage | null): InboxMessage {
  return { id: crypto.randomUUID(), direction: 'OUTGOING', type, text, sentAt: new Date().toISOString(), status: 'SENDING', failureReason: null, sender: 'AGENT', sentByName, templateName: template?.name ?? null, templateLanguage: template?.language ?? null, choices: null };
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

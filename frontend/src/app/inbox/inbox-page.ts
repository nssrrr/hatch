import { Component, computed, DestroyRef, inject, linkedSignal, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Mascot } from '../shared/mascot/mascot';
import { ChatView } from './chat-view';
import { ContactAvatar } from './contact-avatar';
import { contactLabel, previewOf, timeAgo } from './inbox-display';
import { Conversation, InboxMessage } from './inbox.models';
import { InboxService } from './inbox.service';

// Polling until 005 pushes new messages over the WebSocket
export const INBOX_REFRESH_MS = 5000;

@Component({
  selector: 'hatch-inbox-page',
  imports: [ChatView, ContactAvatar, Mascot, RouterLink],
  templateUrl: './inbox-page.html',
  styleUrl: './inbox-page.scss',
})
export class InboxPage {
  private readonly inbox = inject(InboxService);
  private readonly selectedId = signal<string | null>(null);
  private readonly now = signal(Date.now());

  protected readonly conversations = this.inbox.conversations();
  // A failed refresh keeps the last list on screen instead of emptying it
  protected readonly conversationList = linkedSignal<Conversation[] | undefined, Conversation[]>({ source: () => (this.conversations.hasValue() ? this.conversations.value() : undefined), computation: (latest, previous) => latest ?? previous?.value ?? [] });
  // Looked up in the current list, so switching workspace closes a chat from the old one
  protected readonly selected = computed(() => this.conversationList().find((conversation) => conversation.id === this.selectedId()));
  private readonly selectedConversationId = computed(() => this.selected()?.id);

  protected readonly messages = this.inbox.messages(this.selectedConversationId);
  protected readonly messageList = linkedSignal<InboxMessage[] | undefined, InboxMessage[]>({ source: () => (this.messages.hasValue() ? this.messages.value() : undefined), computation: (latest, previous) => latest ?? previous?.value ?? [] });

  protected readonly isEmpty = computed(() => this.conversations.status() === 'resolved' && this.conversationList().length === 0);
  protected readonly refreshFailed = computed(() => this.conversations.status() === 'error' || this.messages.status() === 'error');

  protected readonly contactLabel = contactLabel;
  protected readonly previewOf = previewOf;

  constructor() {
    const timer = setInterval(() => this.refresh(), INBOX_REFRESH_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(timer));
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

  private refresh(): void {
    this.now.set(Date.now());
    this.conversations.reload();
    this.messages.reload();
  }
}

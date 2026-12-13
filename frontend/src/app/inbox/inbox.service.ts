import { HttpClient, httpResource, HttpResourceRef } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { WORKSPACE_HEADER } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { Conversation, InboxMessage, ReplyRequest, TemplateSendRequest } from './inbox.models';

const CONVERSATIONS_URL = '/api/inbox/conversations';
// How many messages a chat loads at a time: the newest page when it opens, then one more each time the agent scrolls to the top
export const MESSAGES_PAGE_SIZE = 50;

// Call the resources from a component's constructor or field. The workspace is part of each request, so switching workspace reloads.
@Injectable({ providedIn: 'root' })
export class InboxService {
  private readonly http = inject(HttpClient);
  private readonly workspace = inject(WorkspaceService);

  conversations(): HttpResourceRef<Conversation[]> {
    return httpResource<Conversation[]>(() => this.request(CONVERSATIONS_URL), { defaultValue: [] });
  }

  // A chat's newest page of messages, oldest first. Pass a signal of the ID, not of the conversation: the list's polling
  // makes new conversation objects, and a new object would restart the request every time
  messages(conversationId: () => string | undefined): HttpResourceRef<InboxMessage[]> {
    return httpResource<InboxMessage[]>(() => this.messagesRequest(conversationId()), { defaultValue: [] });
  }

  // The page just older than the message `before`, oldest first. A page shorter than MESSAGES_PAGE_SIZE is the chat's start.
  olderMessages(conversationId: string, before: string): Observable<InboxMessage[]> {
    return this.http.get<InboxMessage[]>(`${CONVERSATIONS_URL}/${conversationId}/messages`, { params: { before, limit: MESSAGES_PAGE_SIZE } });
  }

  reply(conversationId: string, reply: ReplyRequest): Observable<InboxMessage> {
    return this.http.post<InboxMessage>(`${CONVERSATIONS_URL}/${conversationId}/messages`, reply);
  }

  // Also once the 24-hour window has closed: that's what templates are for
  sendTemplate(conversationId: string, template: TemplateSendRequest): Observable<InboxMessage> {
    return this.http.post<InboxMessage>(`${CONVERSATIONS_URL}/${conversationId}/templates`, template);
  }

  // Bots stay quiet in the chat until someone hands it back. Replying takes the chat too.
  takeOver(conversationId: string): Observable<void> {
    return this.http.post<void>(`${CONVERSATIONS_URL}/${conversationId}/take-over`, null);
  }

  handBack(conversationId: string): Observable<void> {
    return this.http.post<void>(`${CONVERSATIONS_URL}/${conversationId}/hand-back`, null);
  }

  private messagesRequest(conversationId: string | undefined) {
    if (!conversationId) return undefined;
    const request = this.request(`${CONVERSATIONS_URL}/${conversationId}/messages`);
    if (!request) return undefined;
    return { ...request, params: { limit: MESSAGES_PAGE_SIZE } };
  }

  private request(url: string) {
    const workspaceId = this.workspace.currentId();
    if (!workspaceId) return undefined;
    return { url, headers: { [WORKSPACE_HEADER]: workspaceId } };
  }
}

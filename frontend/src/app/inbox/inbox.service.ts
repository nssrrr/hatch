import { HttpClient, httpResource, HttpResourceRef } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { WORKSPACE_HEADER } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { Conversation, InboxMessage, ReplyRequest } from './inbox.models';

const CONVERSATIONS_URL = '/api/inbox/conversations';

// Call the resources from a component's constructor or field. The workspace is part of each request, so switching workspace reloads.
@Injectable({ providedIn: 'root' })
export class InboxService {
  private readonly http = inject(HttpClient);
  private readonly workspace = inject(WorkspaceService);

  conversations(): HttpResourceRef<Conversation[]> {
    return httpResource<Conversation[]>(() => this.request(CONVERSATIONS_URL), { defaultValue: [] });
  }

  // Pass a signal of the ID, not of the conversation: the list's polling makes new conversation objects, and a new
  // object would restart the request every time
  messages(conversationId: () => string | undefined): HttpResourceRef<InboxMessage[]> {
    return httpResource<InboxMessage[]>(() => this.messagesRequest(conversationId()), { defaultValue: [] });
  }

  reply(conversationId: string, reply: ReplyRequest): Observable<InboxMessage> {
    return this.http.post<InboxMessage>(`${CONVERSATIONS_URL}/${conversationId}/messages`, reply);
  }

  private messagesRequest(conversationId: string | undefined) {
    if (!conversationId) return undefined;
    return this.request(`${CONVERSATIONS_URL}/${conversationId}/messages`);
  }

  private request(url: string) {
    const workspaceId = this.workspace.currentId();
    if (!workspaceId) return undefined;
    return { url, headers: { [WORKSPACE_HEADER]: workspaceId } };
  }
}

import { HttpClient, httpResource, HttpResourceRef } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { WORKSPACE_HEADER } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { ConnectAccountRequest, WhatsAppAccount } from './whatsapp-account.models';

const ACCOUNTS_URL = '/api/whatsapp/accounts';

@Injectable({ providedIn: 'root' })
export class WhatsAppAccountsService {
  private readonly http = inject(HttpClient);
  private readonly workspace = inject(WorkspaceService);

  // Call from a component's constructor or field. The workspace is part of the request, so switching workspace loads its numbers.
  connectedAccounts(): HttpResourceRef<WhatsAppAccount[]> {
    return httpResource<WhatsAppAccount[]>(() => this.listRequest(), { defaultValue: [] });
  }

  connect(request: ConnectAccountRequest): Observable<WhatsAppAccount> {
    return this.http.post<WhatsAppAccount>(ACCOUNTS_URL, request);
  }

  private listRequest() {
    const workspaceId = this.workspace.currentId();
    if (!workspaceId) return undefined;
    return { url: ACCOUNTS_URL, headers: { [WORKSPACE_HEADER]: workspaceId } };
  }
}

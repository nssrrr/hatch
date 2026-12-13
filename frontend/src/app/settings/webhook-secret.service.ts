import { HttpClient, httpResource, HttpResourceRef, HttpResourceRequest } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { WORKSPACE_HEADER } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { WebhookSecret } from './webhook-secret.models';

const SECRET_URL = '/api/connections/webhook-secret';

@Injectable({ providedIn: 'root' })
export class WebhookSecretService {
  private readonly http = inject(HttpClient);
  private readonly workspace = inject(WorkspaceService);

  // Call from a component's constructor or field. The workspace is part of the request, so switching workspace loads its
  // secret. The first look makes one.
  secret(): HttpResourceRef<WebhookSecret | undefined> {
    return httpResource<WebhookSecret>(() => this.secretRequest());
  }

  rotate(): Observable<WebhookSecret> {
    return this.http.post<WebhookSecret>(SECRET_URL + '/rotate', null);
  }

  private secretRequest(): HttpResourceRequest | undefined {
    const workspaceId = this.workspace.currentId();
    if (!workspaceId) return undefined;
    return { url: SECRET_URL, headers: { [WORKSPACE_HEADER]: workspaceId } };
  }
}

import { HttpClient, httpResource, HttpResourceRef } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { WORKSPACE_HEADER } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { Template, TemplateSyncResult } from './templates.models';

const TEMPLATES_URL = '/api/templates';

@Injectable({ providedIn: 'root' })
export class TemplatesService {
  private readonly http = inject(HttpClient);
  private readonly workspace = inject(WorkspaceService);

  // Call from a component's constructor or field. The workspace is part of the request, so switching workspace loads its templates.
  templates(): HttpResourceRef<Template[]> {
    return httpResource<Template[]>(() => this.listRequest(), { defaultValue: [] });
  }

  // Fetches every template from Meta for the workspace's business accounts
  sync(): Observable<TemplateSyncResult> {
    return this.http.post<TemplateSyncResult>(`${TEMPLATES_URL}/sync`, null);
  }

  private listRequest() {
    const workspaceId = this.workspace.currentId();
    if (!workspaceId) return undefined;
    return { url: TEMPLATES_URL, headers: { [WORKSPACE_HEADER]: workspaceId } };
  }
}

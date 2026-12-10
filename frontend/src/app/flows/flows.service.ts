import { HttpClient, httpResource, HttpResourceRef } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { WORKSPACE_HEADER } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { Flow, FlowSummary, PublishResult, SaveFlowRequest } from './flow.models';

const FLOWS_URL = '/api/flows';

// Call the resources from a component's constructor or field. The workspace is part of each request, so switching workspace reloads.
@Injectable({ providedIn: 'root' })
export class FlowsService {
  private readonly http = inject(HttpClient);
  private readonly workspace = inject(WorkspaceService);

  flows(): HttpResourceRef<FlowSummary[]> {
    return httpResource<FlowSummary[]>(() => this.request(FLOWS_URL), { defaultValue: [] });
  }

  flow(flowId: () => string | undefined): HttpResourceRef<Flow | undefined> {
    return httpResource<Flow>(() => this.flowRequest(flowId()));
  }

  // "Hatch a new bot": the new flow comes back with its trigger already placed
  hatch(name: string): Observable<Flow> {
    return this.http.post<Flow>(FLOWS_URL, { name });
  }

  save(flowId: string, draft: SaveFlowRequest): Observable<Flow> {
    return this.http.put<Flow>(`${FLOWS_URL}/${flowId}`, draft);
  }

  // Refused with 400 and problems: FlowProblem[] when the draft isn't ready
  publish(flowId: string): Observable<PublishResult> {
    return this.http.post<PublishResult>(`${FLOWS_URL}/${flowId}/publish`, null);
  }

  unpublish(flowId: string): Observable<void> {
    return this.http.post<void>(`${FLOWS_URL}/${flowId}/unpublish`, null);
  }

  private flowRequest(flowId: string | undefined) {
    if (!flowId) return undefined;
    return this.request(`${FLOWS_URL}/${flowId}`);
  }

  private request(url: string) {
    const workspaceId = this.workspace.currentId();
    if (!workspaceId) return undefined;
    return { url, headers: { [WORKSPACE_HEADER]: workspaceId } };
  }
}

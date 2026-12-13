import { httpResource, HttpResourceRef, HttpResourceRequest } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { WORKSPACE_HEADER } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { ActivityItem, ActivityNumbers, Progress } from './activity.models';

const ACTIVITY_URL = '/api/activity';
const NUMBERS_URL = '/api/activity/numbers';
const PROGRESS_URL = '/api/progress';

// Call the resource from a component's constructor or field. The workspace is part of the request, so switching workspace reloads.
@Injectable({ providedIn: 'root' })
export class ActivityService {
  private readonly workspace = inject(WorkspaceService);

  feed(): HttpResourceRef<ActivityItem[]> {
    return httpResource<ActivityItem[]>(() => this.request(ACTIVITY_URL), { defaultValue: [] });
  }

  numbers(): HttpResourceRef<ActivityNumbers | undefined> {
    return httpResource<ActivityNumbers>(() => this.request(NUMBERS_URL));
  }

  progress(): HttpResourceRef<Progress | undefined> {
    return httpResource<Progress>(() => this.request(PROGRESS_URL));
  }

  private request(url: string): HttpResourceRequest | undefined {
    const workspaceId = this.workspace.currentId();
    if (!workspaceId) return undefined;
    return { url, headers: { [WORKSPACE_HEADER]: workspaceId } };
  }
}

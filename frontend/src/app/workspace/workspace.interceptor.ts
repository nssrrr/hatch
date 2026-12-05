import { HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { WorkspaceService } from './workspace.service';

export const WORKSPACE_HEADER = 'X-Workspace-Id';

// Adds the current workspace to every API call. The gateway checks it on calls that reach a service and drops it elsewhere.
export const workspaceInterceptor: HttpInterceptorFn = (request, next) => {
  const workspaceId = inject(WorkspaceService).currentId();
  if (!workspaceId) return next(request);
  if (!request.url.startsWith('/api/')) return next(request);
  return next(request.clone({ setHeaders: { [WORKSPACE_HEADER]: workspaceId } }));
};

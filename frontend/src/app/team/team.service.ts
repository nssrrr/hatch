import { HttpClient, httpResource, HttpResourceRef, HttpResourceRequest } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { WORKSPACE_HEADER } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { Invite, InvitePreview, JoinedWorkspace, NewInvite, TeamMember } from './team.models';

const MEMBERS_URL = '/api/workspaces/members';
const INVITES_URL = '/api/workspaces/invites';

// The workspace's team, and joining one from an invite link. An invite's token travels after the # of the link and in
// request bodies, never in a URL a server sees (decisions.md, 2026-12-13).
@Injectable({ providedIn: 'root' })
export class TeamService {
  private readonly http = inject(HttpClient);
  private readonly workspace = inject(WorkspaceService);

  // Call from a component's constructor or field. The workspace is part of the request, so switching workspace loads its team.
  members(): HttpResourceRef<TeamMember[] | undefined> {
    return httpResource<TeamMember[]>(() => this.inCurrentWorkspace(MEMBERS_URL));
  }

  // Same as members(): call from a constructor or field
  invites(): HttpResourceRef<Invite[] | undefined> {
    return httpResource<Invite[]>(() => this.inCurrentWorkspace(INVITES_URL));
  }

  invite(email: string): Observable<NewInvite> {
    return this.http.post<NewInvite>(INVITES_URL, { email });
  }

  // Someone else, by the owner; or yourself, which is leaving
  remove(userId: string): Observable<void> {
    return this.http.delete<void>(`${MEMBERS_URL}/${userId}`);
  }

  revoke(inviteId: string): Observable<void> {
    return this.http.delete<void>(`${INVITES_URL}/${inviteId}`);
  }

  lookup(token: string): Observable<InvitePreview> {
    return this.http.post<InvitePreview>('/api/invites/lookup', { token });
  }

  accept(token: string): Observable<JoinedWorkspace> {
    return this.http.post<JoinedWorkspace>('/api/invites/accept', { token });
  }

  private inCurrentWorkspace(url: string): HttpResourceRequest | undefined {
    const workspaceId = this.workspace.currentId();
    if (!workspaceId) return undefined;
    return { url, headers: { [WORKSPACE_HEADER]: workspaceId } };
  }
}

export function inviteLink(token: string, origin: string = window.location.origin): string {
  return `${origin}/join#${token}`;
}

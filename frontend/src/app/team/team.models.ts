import { WorkspaceSummary } from '../workspace/workspace.models';

// Someone on the workspace's team, as platform-service's TeamMember returns it. userId is the same as /api/me's id.
export interface TeamMember {
  userId: string;
  name: string;
  email: string;
  role: WorkspaceSummary['role'];
  joinedAt: string;
}

// A pending invite, as platform-service's InviteDto returns it. invitedBy is a name. An expired one stays listed until
// it's replaced or revoked.
export interface Invite {
  id: string;
  email: string;
  invitedBy: string;
  createdAt: string;
  expiresAt: string;
  expired: boolean;
}

// The answer to Invite. The token is only ever shown here: Hatch keeps just a fingerprint of it.
export interface NewInvite {
  invite: Invite;
  token: string;
}

// What the join page shows before someone accepts
export interface InvitePreview {
  workspaceName: string;
  invitedBy: string;
  email: string;
  expiresAt: string;
}

export interface JoinedWorkspace {
  workspaceId: string;
  workspaceName: string;
}

import { WorkspaceSummary } from '../workspace/workspace.models';

// The signed-in user, as platform-service's GET /api/me returns it (MeDto). Their personal workspace comes first.
export interface Me {
  id: string;
  name: string;
  email: string;
  workspaces: WorkspaceSummary[];
}

// "Demo Owner" becomes "DO", "demo" becomes "D"
export function initialsOf(name: string): string {
  const words = name.trim().split(/\s+/).slice(0, 2);
  return words.map((word) => word.charAt(0).toUpperCase()).join('');
}

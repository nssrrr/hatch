import { Injectable, signal } from '@angular/core';
import { WorkspaceSummary } from './workspace.models';

const STORAGE_KEY = 'hatch-workspace';

// The workspace the app is working in. Every API call carries it (see workspace.interceptor.ts), and the gateway checks
// the user belongs to it. Remembered per browser, so Hatch reopens where you left off.
@Injectable({ providedIn: 'root' })
export class WorkspaceService {
  private readonly selectedId = signal<string | null>(localStorage.getItem(STORAGE_KEY));
  readonly currentId = this.selectedId.asReadonly();

  select(workspaceId: string): void {
    this.selectedId.set(workspaceId);
    localStorage.setItem(STORAGE_KEY, workspaceId);
  }

  // /api/me lists the personal workspace first
  selectRememberedOrPersonal(workspaces: WorkspaceSummary[]): void {
    const remembered = workspaces.find((workspace) => workspace.id === this.selectedId());
    if (remembered) return;
    const personal = workspaces[0];
    if (!personal) return;
    this.select(personal.id);
  }
}

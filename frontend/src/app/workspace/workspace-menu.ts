import { Component, computed, inject, input, signal } from '@angular/core';
import { WorkspaceSummary } from './workspace.models';
import { WorkspaceService } from './workspace.service';

// The current workspace's name, which opens a menu to switch to another workspace the user belongs to
@Component({
  selector: 'hatch-workspace-menu',
  templateUrl: './workspace-menu.html',
  styleUrl: './workspace-menu.scss',
})
export class WorkspaceMenu {
  private readonly workspaceService = inject(WorkspaceService);
  readonly workspaces = input.required<WorkspaceSummary[]>();
  protected readonly open = signal(false);
  protected readonly current = computed(() => this.workspaces().find((workspace) => this.isCurrent(workspace.id)));

  protected toggle(): void {
    this.open.update((open) => !open);
  }

  protected choose(workspaceId: string): void {
    this.workspaceService.select(workspaceId);
    this.open.set(false);
  }

  protected isCurrent(workspaceId: string): boolean {
    return workspaceId === this.workspaceService.currentId();
  }
}

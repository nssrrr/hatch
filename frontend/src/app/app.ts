import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRouteSnapshot, NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';
import { initialsOf } from './auth/auth.models';
import { AuthService } from './auth/auth.service';
import { Icon, IconName } from './shared/icon/icon';
import { Mascot } from './shared/mascot/mascot';
import { ThemeService } from './shared/theme/theme.service';
import { WorkspaceMenu } from './workspace/workspace-menu';

interface NavItem {
  path: string;
  label: string;
  icon: IconName;
}

const NAV_ITEMS: NavItem[] = [
  { path: '/dashboard', label: 'Dashboard', icon: 'dashboard' },
  { path: '/flows', label: 'Flows', icon: 'flows' },
  { path: '/inbox', label: 'Inbox', icon: 'inbox' },
  { path: '/templates', label: 'Templates', icon: 'templates' },
  { path: '/settings', label: 'Settings', icon: 'settings' },
];

const SIDEBAR_STORAGE_KEY = 'hatch-sidebar-collapsed';

@Component({
  selector: 'hatch-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon, Mascot, WorkspaceMenu],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  protected readonly theme = inject(ThemeService);
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  protected readonly navItems = NAV_ITEMS;
  protected readonly initials = computed(() => initialsOf(this.auth.user()?.name ?? ''));
  protected readonly themeToggleLabel = computed(() => (this.theme.isDark() ? 'Switch to light mode' : 'Switch to dark mode'));
  protected readonly themeToggleIcon = computed<IconName>(() => (this.theme.isDark() ? 'sun' : 'moon'));

  protected readonly collapsed = signal(savedCollapsed());
  protected readonly sidebarToggleLabel = computed(() => (this.collapsed() ? 'Expand sidebar' : 'Collapse sidebar'));
  protected readonly sidebarToggleIcon = computed<IconName>(() => (this.collapsed() ? 'expand' : 'collapse'));

  constructor() {
    const navigations = this.router.events.pipe(filter((event) => event instanceof NavigationEnd));
    navigations.pipe(takeUntilDestroyed()).subscribe(() => this.collapsed.set(this.routeCollapsesSidebar() || savedCollapsed()));
  }

  // On a page that collapses the rail (the flow builder), opening it is for this visit only: the saved choice is for the other pages.
  protected toggleSidebar(): void {
    const next = !this.collapsed();
    this.collapsed.set(next);
    if (this.routeCollapsesSidebar()) return;
    localStorage.setItem(SIDEBAR_STORAGE_KEY, String(next));
  }

  private routeCollapsesSidebar(): boolean {
    let route: ActivatedRouteSnapshot = this.router.routerState.snapshot.root;
    while (route.firstChild) route = route.firstChild;
    return route.data['collapseSidebar'] === true;
  }
}

function savedCollapsed(): boolean {
  return localStorage.getItem(SIDEBAR_STORAGE_KEY) === 'true';
}

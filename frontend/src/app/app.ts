import { Component, computed, inject } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { Icon, IconName } from './shared/icon/icon';
import { Mascot } from './shared/mascot/mascot';
import { ThemeService } from './shared/theme/theme.service';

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

@Component({
  selector: 'hatch-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, Icon, Mascot],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  protected readonly theme = inject(ThemeService);
  protected readonly navItems = NAV_ITEMS;
  protected readonly themeToggleLabel = computed(() => (this.theme.isDark() ? 'Switch to light mode' : 'Switch to dark mode'));
  protected readonly themeToggleIcon = computed<IconName>(() => (this.theme.isDark() ? 'sun' : 'moon'));
}

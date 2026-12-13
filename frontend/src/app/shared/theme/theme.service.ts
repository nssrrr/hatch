import { computed, effect, Injectable, signal } from '@angular/core';

type Theme = 'light' | 'dark';

const STORAGE_KEY = 'hatch-theme';

// The sign-in pages are Keycloak's, on auth.<this host>, so they can't read localStorage. A picked theme is also kept in
// this cookie, which they read (infra/keycloak/themes/hatch/login/resources/js/hatch-theme.js). Keep the name in step.
export const SIGN_IN_THEME_COOKIE = 'hatch-theme';
const ONE_YEAR_IN_SECONDS = 365 * 24 * 60 * 60;

@Injectable({ providedIn: 'root' })
export class ThemeService {
  private readonly theme = signal<Theme>(startingTheme());
  readonly isDark = computed(() => this.theme() === 'dark');

  constructor() {
    effect(() => {
      document.documentElement.dataset['theme'] = this.theme();
    });
    const saved = savedTheme();
    if (saved) shareWithSignIn(saved);
  }

  toggle(): void {
    const next: Theme = this.isDark() ? 'light' : 'dark';
    this.theme.set(next);
    localStorage.setItem(STORAGE_KEY, next);
    shareWithSignIn(next);
  }
}

function startingTheme(): Theme {
  const saved = savedTheme();
  if (saved) return saved;
  const prefersDark = window.matchMedia?.('(prefers-color-scheme: dark)').matches;
  return prefersDark ? 'dark' : 'light';
}

function savedTheme(): Theme | undefined {
  const saved = localStorage.getItem(STORAGE_KEY);
  if (saved === 'light' || saved === 'dark') return saved;
  return undefined;
}

// On this host and every host under it (auth.<this host> on staging). localhost has no dot, and a host-only cookie there is
// already seen by Keycloak on another port.
function shareWithSignIn(theme: Theme): void {
  const host = location.hostname;
  const domain = host.includes('.') ? `; Domain=${host}` : '';
  const secure = location.protocol === 'https:' ? '; Secure' : '';
  document.cookie = `${SIGN_IN_THEME_COOKIE}=${theme}; Path=/; Max-Age=${ONE_YEAR_IN_SECONDS}; SameSite=Lax${domain}${secure}`;
}

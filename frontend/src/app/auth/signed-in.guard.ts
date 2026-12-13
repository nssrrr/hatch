import { inject } from '@angular/core';
import { CanActivateFn, Router, UrlTree } from '@angular/router';
import { Me } from './auth.models';
import { AuthService } from './auth.service';

// The page a signed-out visitor opened. The gateway always sends people back to / after Keycloak, so this is how an invite
// link or a deep link survives signing in. localStorage, not sessionStorage: a new account confirms its email from a link
// that opens in another tab, and that tab is the one that comes back signed in (018). Kept for a day, as long as that link works.
const SAVED_PAGE_KEY = 'hatch-saved-page';
const KEEP_FOR_MS = 24 * 60 * 60 * 1000;

// Where the gateway lands everyone. Opening one says nothing about where someone was going, so it never replaces a saved
// page: "« Back to Hatch" after confirming an email opens / signed out, and must not lose the invite they started from.
const LANDING_PAGES = ['/', '/dashboard'];

interface SavedPage {
  url: string;
  savedAt: number;
}

// Sections of the app need a signed-in user. Signed out: go to Keycloak, and come back to the same page afterwards.
// Hatch unreachable: show the status page, which says what's down, instead of bouncing between the app and the login page.
export const signedInGuard: CanActivateFn = async (_route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  let user: Me | null;
  try {
    user = await auth.loadUser();
  } catch (error) {
    console.error('Loading /api/me failed', error);
    return router.parseUrl('/status');
  }
  if (user) return pageAfterSignIn(router);
  savePage(state.url);
  auth.signIn();
  return false;
};

function savePage(url: string): void {
  if (LANDING_PAGES.includes(url)) return;
  const page: SavedPage = { url, savedAt: Date.now() };
  localStorage.setItem(SAVED_PAGE_KEY, JSON.stringify(page));
}

// The saved page, once: parseUrl keeps it inside the app, fragment and all. Removed before it's parsed, so a damaged entry
// fails one navigation, not every one after it.
function pageAfterSignIn(router: Router): true | UrlTree {
  const stored = localStorage.getItem(SAVED_PAGE_KEY);
  if (!stored) return true;
  localStorage.removeItem(SAVED_PAGE_KEY);
  const page = JSON.parse(stored) as SavedPage;
  if (Date.now() - page.savedAt > KEEP_FOR_MS) return true;
  return router.parseUrl(page.url);
}

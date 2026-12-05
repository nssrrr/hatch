import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from './auth.service';

// Sections of the app need a signed-in user. Signed out: go to Keycloak. Hatch unreachable: show the status page,
// which says what's down, instead of bouncing between the app and the login page.
export const signedInGuard: CanActivateFn = async () => {
  const auth = inject(AuthService);
  const router = inject(Router);
  try {
    const user = await auth.loadUser();
    if (user) return true;
    auth.signIn();
    return false;
  } catch (error) {
    console.error('Loading /api/me failed', error);
    return router.parseUrl('/status');
  }
};

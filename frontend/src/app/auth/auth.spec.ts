import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, provideRouter, RouterStateSnapshot, UrlTree } from '@angular/router';
import { initialsOf } from './auth.models';
import { AuthService } from './auth.service';
import { signedInGuard } from './signed-in.guard';

const DEMO_USER = { id: 'user-1', name: 'Demo Owner', email: 'demo@hatch.test', workspaces: [{ id: 'workspace-1', name: "Demo's workspace", role: 'OWNER' }] };

describe('Signing in', () => {
  let http: HttpTestingController;
  let auth: AuthService;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    auth = TestBed.inject(AuthService);
    vi.spyOn(auth, 'signIn').mockImplementation(() => undefined);
  });

  it('lets a signed-in user in and remembers who they are', async () => {
    const allowed = runGuard();
    http.expectOne('/api/me').flush(DEMO_USER);
    expect(await allowed).toBe(true);
    expect(auth.user()).toEqual(DEMO_USER);
  });

  it('sends a signed-out user to the Keycloak login', async () => {
    const allowed = runGuard();
    http.expectOne('/api/me').flush(null, { status: 401, statusText: 'Unauthorized' });
    expect(await allowed).toBe(false);
    expect(auth.signIn).toHaveBeenCalled();
  });

  it('shows the status page when Hatch cannot be reached, instead of looping through the login', async () => {
    const logged = vi.spyOn(console, 'error').mockImplementation(() => undefined);
    const allowed = runGuard();
    http.expectOne('/api/me').flush(null, { status: 503, statusText: 'Service Unavailable' });
    const target = (await allowed) as UrlTree;
    expect(target.toString()).toBe('/status');
    expect(auth.signIn).not.toHaveBeenCalled();
    expect(logged).toHaveBeenCalled();
  });
});

describe('Avatar initials', () => {
  it('take the first letter of the first two names', () => {
    expect(initialsOf('Demo Owner')).toBe('DO');
  });

  it('cope with a single name and stray spaces', () => {
    expect(initialsOf('  demo  ')).toBe('D');
  });
});

function runGuard(): Promise<unknown> {
  const route = {} as ActivatedRouteSnapshot;
  const state = {} as RouterStateSnapshot;
  return TestBed.runInInjectionContext(() => signedInGuard(route, state)) as Promise<unknown>;
}

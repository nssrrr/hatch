import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Me } from '../auth/auth.models';
import { AuthService } from '../auth/auth.service';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { JoinPage } from './join-page';
import { InvitePreview } from './team.models';

const LOOKUP_URL = '/api/invites/lookup';
const ACCEPT_URL = '/api/invites/accept';

const SAM: Me = { id: 'user-2', name: 'Sam Teammate', email: 'sam@hatch.test', workspaces: [{ id: 'workspace-sam', name: "Sam's workspace", role: 'OWNER' }] };
const SAM_JOINED: Me = { ...SAM, workspaces: [...SAM.workspaces, { id: 'workspace-bakery', name: 'Bakery Bros', role: 'MEMBER' }] };
const PREVIEW: InvitePreview = { workspaceName: 'Bakery Bros', invitedBy: 'Olive Owner', email: 'Sam@hatch.test', expiresAt: '2026-12-20T10:00:00Z' };

@Component({ template: '' })
class DashboardStub {}

describe('JoinPage', () => {
  let http: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideRouter([{ path: 'join', component: JoinPage }, { path: 'dashboard', component: DashboardStub }]), provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    const loaded = TestBed.inject(AuthService).loadUser();
    http.expectOne('/api/me').flush(SAM);
    await loaded;
  });

  afterEach(() => localStorage.clear());

  it('reads the token after the # and shows who invited you to which workspace', async () => {
    const harness = await openLink('/join#token-1');
    const lookup = http.expectOne({ method: 'POST', url: LOOKUP_URL });
    expect(lookup.request.body).toEqual({ token: 'token-1' });
    lookup.flush(PREVIEW);
    await harness.fixture.whenStable();
    expect(text(harness, '.join-title')).toBe('Olive Owner invited you to join Bakery Bros');
  });

  it('joins, switches to the new workspace and opens its dashboard', async () => {
    const harness = await openLink('/join#token-1');
    http.expectOne(LOOKUP_URL).flush(PREVIEW);
    await harness.fixture.whenStable();
    button(harness, 'Join workspace')!.click();
    const accept = http.expectOne({ method: 'POST', url: ACCEPT_URL });
    expect(accept.request.body).toEqual({ token: 'token-1' });
    accept.flush({ workspaceId: 'workspace-bakery', workspaceName: 'Bakery Bros' });
    const me = await vi.waitFor(() => http.expectOne('/api/me'));
    me.flush(SAM_JOINED);
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/dashboard'));
    expect(TestBed.inject(WorkspaceService).currentId()).toBe('workspace-bakery');
    expect(TestBed.inject(AuthService).user()?.workspaces).toHaveLength(2);
  });

  it('says why an invite can’t be used', async () => {
    const harness = await openLink('/join#token-1');
    http.expectOne(LOOKUP_URL).flush({ detail: 'This invite has expired. Ask for a new link.' }, { status: 410, statusText: 'Gone' });
    await harness.fixture.whenStable();
    expect(text(harness, '.join-title')).toBe('This invite can’t be used');
    expect(text(harness, '.join-body')).toBe('This invite has expired. Ask for a new link.');
  });

  it('asks someone signed in with another address to switch accounts instead of joining', async () => {
    const harness = await openLink('/join#token-1');
    http.expectOne(LOOKUP_URL).flush({ ...PREVIEW, email: 'max@hatch.test' });
    await harness.fixture.whenStable();
    expect(text(harness, '.mismatch')).toContain('This invite is for max@hatch.test, and you’re signed in as sam@hatch.test.');
    expect(button(harness, 'Join workspace')).toBeUndefined();
  });

  it('asks someone whose email isn’t confirmed to sign out and confirm it, instead of sending them away', async () => {
    const harness = await openLink('/join#token-1');
    http.expectOne(LOOKUP_URL).flush(PREVIEW);
    await harness.fixture.whenStable();
    button(harness, 'Join workspace')!.click();
    const refusal = { detail: 'Confirm your email address before you join.', code: 'email-not-confirmed' };
    http.expectOne(ACCEPT_URL).flush(refusal, { status: 403, statusText: 'Forbidden' });
    await harness.fixture.whenStable();
    expect(text(harness, '.join-title')).toBe('Confirm your email first');
    expect(text(harness, '.join-body')).toBe('Confirm your email address before you join.');
    expect(button(harness, 'Sign out')).toBeDefined();
  });

  it('explains a link that lost its token, without asking the server', async () => {
    const harness = await openLink('/join');
    http.expectNone(LOOKUP_URL);
    expect(text(harness, '.join-body')).toContain('This invite link is incomplete.');
  });
});

async function openLink(url: string): Promise<RouterTestingHarness> {
  const harness = await RouterTestingHarness.create();
  await harness.navigateByUrl(url);
  return harness;
}

function text(harness: RouterTestingHarness, selector: string): string {
  return harness.routeNativeElement?.querySelector(selector)?.textContent?.trim() ?? '';
}

function button(harness: RouterTestingHarness, label: string): HTMLButtonElement | undefined {
  const buttons = [...(harness.routeNativeElement?.querySelectorAll<HTMLButtonElement>('button') ?? [])];
  return buttons.find((candidate) => candidate.textContent?.trim() === label);
}

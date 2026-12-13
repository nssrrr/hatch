import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { Me } from '../auth/auth.models';
import { AuthService } from '../auth/auth.service';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { TeamCard } from './team-card';
import { Invite, NewInvite, TeamMember } from './team.models';

const MEMBERS_URL = '/api/workspaces/members';
const INVITES_URL = '/api/workspaces/invites';
const DAY_MS = 24 * 60 * 60 * 1000;

// Owner of their own workspace, member of someone else's
const OLIVE: Me = { id: 'user-1', name: 'Olive Owner', email: 'olive@hatch.test', workspaces: [{ id: 'workspace-1', name: "Olive's workspace", role: 'OWNER' }, { id: 'workspace-2', name: 'Bakery Bros', role: 'MEMBER' }] };
const TEAM: TeamMember[] = [{ userId: 'user-1', name: 'Olive Owner', email: 'olive@hatch.test', role: 'OWNER', joinedAt: '2026-12-01T10:00:00Z' }, { userId: 'user-2', name: 'Sam Teammate', email: 'sam@hatch.test', role: 'MEMBER', joinedAt: '2026-12-13T10:00:00Z' }];
// The other workspace, where Olive is a member
const BAKERY_TEAM: TeamMember[] = [{ userId: 'user-9', name: 'Bea Baker', email: 'bea@hatch.test', role: 'OWNER', joinedAt: '2026-11-01T10:00:00Z' }, { userId: 'user-1', name: 'Olive Owner', email: 'olive@hatch.test', role: 'MEMBER', joinedAt: '2026-12-13T10:00:00Z' }];
const SAMS_INVITE: Invite = { id: 'invite-1', email: 'sam@hatch.test', invitedBy: 'Olive Owner', createdAt: '2026-12-13T10:00:00Z', expiresAt: '2026-12-20T10:00:00Z', expired: false };
const CREATED: NewInvite = { invite: SAMS_INVITE, token: 'token-1' };

describe('TeamCard', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [TeamCard], providers: [provideRouter([{ path: 'dashboard', children: [] }]), provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => localStorage.clear());

  it('lets the owner invite someone and shows the link to send them', async () => {
    const fixture = await openIn('workspace-1');
    type(fixture, ' sam@hatch.test ');
    submit(fixture);
    const invite = http.expectOne({ method: 'POST', url: INVITES_URL });
    expect(invite.request.body).toEqual({ email: 'sam@hatch.test' });
    expect(invite.request.headers.get('X-Workspace-Id')).toBe('workspace-1');
    invite.flush(CREATED);
    await answerInvites(fixture, [SAMS_INVITE]);
    expect(text(fixture, '.invite-ready-title')).toBe('Invite ready for sam@hatch.test');
    expect(text(fixture, '.link')).toBe(`${window.location.origin}/join#token-1`);
    expect(texts(fixture, '.invited .person-name')).toEqual(['sam@hatch.test']);
  });

  it('shows why an invite was refused', async () => {
    const fixture = await openIn('workspace-1');
    type(fixture, 'olive@hatch.test');
    submit(fixture);
    http.expectOne({ method: 'POST', url: INVITES_URL }).flush({ detail: 'olive@hatch.test is already on this team.' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(text(fixture, '.error')).toBe('olive@hatch.test is already on this team.');
  });

  it('keeps Invite disabled until an address is typed', async () => {
    const fixture = await openIn('workspace-1');
    expect(element(fixture).querySelector<HTMLButtonElement>('button[type=submit]')?.disabled).toBe(true);
  });

  it('lists the team with the owner marked, and you as you', async () => {
    const fixture = await openIn('workspace-1', TEAM);
    expect(texts(fixture, '.member-name')).toEqual(['Olive Owner', 'Sam Teammate']);
    expect(element(fixture).querySelector('.person')?.querySelector('.you')?.textContent).toBe('You');
    expect(texts(fixture, '.you')).toHaveLength(1);
    expect(texts(fixture, '.pill')).toEqual(['Owner', 'Member']);
    expect(texts(fixture, '.avatar')).toEqual(['OO', 'ST']);
  });

  it('says how long an invite still works', async () => {
    const fiveDaysLeft = { ...SAMS_INVITE, expiresAt: new Date(Date.now() + 5 * DAY_MS).toISOString() };
    const fixture = await openIn('workspace-1', TEAM, [fiveDaysLeft]);
    expect(text(fixture, '.invited .person-meta')).toMatch(/Invited by Olive Owner\s*· Expires in \d days/);
  });

  it('marks an expired invite as expired', async () => {
    const fixture = await openIn('workspace-1', TEAM, [{ ...SAMS_INVITE, expired: true }]);
    expect(text(fixture, '.expired .status')).toBe('· Expired');
  });

  it('revokes an invite and takes it off the list', async () => {
    const fixture = await openIn('workspace-1', TEAM, [SAMS_INVITE]);
    await click(fixture, 'Revoke');
    const revoke = http.expectOne({ method: 'DELETE', url: `${INVITES_URL}/invite-1` });
    expect(revoke.request.headers.get('X-Workspace-Id')).toBe('workspace-1');
    revoke.flush(null);
    await answerInvites(fixture, []);
    expect(element(fixture).querySelector('.invited')).toBeNull();
  });

  it('takes an invite off the list when it was gone already', async () => {
    const fixture = await openIn('workspace-1', TEAM, [SAMS_INVITE]);
    await click(fixture, 'Revoke');
    http.expectOne({ method: 'DELETE', url: `${INVITES_URL}/invite-1` }).flush({ detail: 'Gone' }, { status: 404, statusText: 'Not Found' });
    await answerInvites(fixture, []);
    expect(element(fixture).querySelector('.error')).toBeNull();
    expect(element(fixture).querySelector('.invited')).toBeNull();
  });

  it('makes a new link for an invite and shows it', async () => {
    const fixture = await openIn('workspace-1', TEAM, [SAMS_INVITE]);
    await click(fixture, 'New link');
    const invite = http.expectOne({ method: 'POST', url: INVITES_URL });
    expect(invite.request.body).toEqual({ email: 'sam@hatch.test' });
    invite.flush({ invite: SAMS_INVITE, token: 'token-2' });
    await answerInvites(fixture, [SAMS_INVITE]);
    expect(text(fixture, '.link')).toBe(`${window.location.origin}/join#token-2`);
  });

  it('tells the owner to copy the link by hand when the browser won’t copy it', async () => {
    Object.defineProperty(navigator, 'clipboard', { value: { writeText: vi.fn().mockRejectedValue(new Error('Not allowed')) }, configurable: true });
    const fixture = await openIn('workspace-1', TEAM, [SAMS_INVITE]);
    await click(fixture, 'New link');
    http.expectOne({ method: 'POST', url: INVITES_URL }).flush(CREATED);
    await answerInvites(fixture, [SAMS_INVITE]);
    await click(fixture, 'Copy link');
    expect(text(fixture, '.copy-failed')).toBe('Your browser didn’t let Hatch copy it. Select the link and copy it yourself.');
  });

  it('keeps an address typed into the form when a new link is made for another invite', async () => {
    const fixture = await openIn('workspace-1', TEAM, [SAMS_INVITE]);
    type(fixture, 'max@hatch.test');
    await click(fixture, 'New link');
    http.expectOne({ method: 'POST', url: INVITES_URL }).flush({ invite: SAMS_INVITE, token: 'token-2' });
    await answerInvites(fixture, [SAMS_INVITE]);
    expect(element(fixture).querySelector<HTMLInputElement>('input[name=email]')!.value).toBe('max@hatch.test');
  });

  it('shows a member the team and invites without the buttons', async () => {
    const fixture = await openIn('workspace-2', TEAM, [SAMS_INVITE]);
    expect(texts(fixture, '.member-name')).toEqual(['Olive Owner', 'Sam Teammate']);
    expect(texts(fixture, '.invited .person-name')).toEqual(['sam@hatch.test']);
    expect(element(fixture).querySelector('form')).toBeNull();
    expect(element(fixture).querySelectorAll('.invited button')).toHaveLength(0);
    expect(text(fixture, '.owner-only')).toBe('Only the workspace’s owner can invite people.');
  });

  it('lets the owner remove a member, after asking', async () => {
    const fixture = await openIn('workspace-1', TEAM);
    await click(fixture, 'Remove');
    expect(text(fixture, '.confirm-question')).toBe('Remove Sam Teammate from the team? They lose access to this workspace within a minute.');
    await click(fixture, 'Yes, remove');
    const remove = http.expectOne({ method: 'DELETE', url: `${MEMBERS_URL}/user-2` });
    expect(remove.request.headers.get('X-Workspace-Id')).toBe('workspace-1');
    remove.flush(null);
    await answerMembers(fixture, [TEAM[0]]);
    expect(texts(fixture, '.member-name')).toEqual(['Olive Owner']);
  });

  it('removes nobody when the owner thinks better of it', async () => {
    const fixture = await openIn('workspace-1', TEAM);
    await click(fixture, 'Remove');
    await click(fixture, 'Cancel');
    await fixture.whenStable();
    http.expectNone({ method: 'DELETE' });
    expect(element(fixture).querySelector('.confirm')).toBeNull();
  });

  it('never offers to remove the owner', async () => {
    const fixture = await openIn('workspace-1', TEAM);
    const ownersRow = element(fixture).querySelector('li[hatch-team-member]')!;
    expect(ownersRow.querySelectorAll('button')).toHaveLength(0);
  });

  it('lets a member leave and takes them to their own workspace', async () => {
    const fixture = await openIn('workspace-2', BAKERY_TEAM);
    expect(buttonLabels(fixture)).toEqual(['Leave']);
    await click(fixture, 'Leave');
    await click(fixture, 'Yes, leave');
    http.expectOne({ method: 'DELETE', url: `${MEMBERS_URL}/user-1` }).flush(null);
    await fixture.whenStable();
    http.expectOne('/api/me').flush({ ...OLIVE, workspaces: [OLIVE.workspaces[0]] });
    // Reloading who they are, switching and navigating happen after the request, outside what whenStable waits for
    await vi.waitFor(() => expect(TestBed.inject(Router).url).toBe('/dashboard'));
    expect(TestBed.inject(WorkspaceService).currentId()).toBe('workspace-1');
  });

  it('says so when the team can’t be loaded', async () => {
    const fixture = await openWith('workspace-1', (members, invites) => {
      members.flush(null, { status: 500, statusText: 'Server Error' });
      invites.flush([]);
    });
    expect(text(fixture, '.error')).toBe('Couldn’t load the team just now. Reload the page to try again.');
  });
});

async function openIn(workspaceId: string, members: TeamMember[] = [], invites: Invite[] = []): Promise<ComponentFixture<TeamCard>> {
  return openWith(workspaceId, (membersRequest, invitesRequest) => {
    membersRequest.flush(members);
    invitesRequest.flush(invites);
  });
}

type Answer = (members: ReturnType<HttpTestingController['expectOne']>, invites: ReturnType<HttpTestingController['expectOne']>) => void;

async function openWith(workspaceId: string, answer: Answer): Promise<ComponentFixture<TeamCard>> {
  const http = TestBed.inject(HttpTestingController);
  const loaded = TestBed.inject(AuthService).loadUser();
  http.expectOne('/api/me').flush(OLIVE);
  await loaded;
  TestBed.inject(WorkspaceService).select(workspaceId);
  const fixture = TestBed.createComponent(TeamCard);
  TestBed.tick();
  answer(http.expectOne(MEMBERS_URL), http.expectOne({ method: 'GET', url: INVITES_URL }));
  await fixture.whenStable();
  return fixture;
}

// After an invite changes, the card loads the list again
async function answerInvites(fixture: ComponentFixture<TeamCard>, invites: Invite[]): Promise<void> {
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne({ method: 'GET', url: INVITES_URL }).flush(invites);
  await fixture.whenStable();
}

async function answerMembers(fixture: ComponentFixture<TeamCard>, members: TeamMember[]): Promise<void> {
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne(MEMBERS_URL).flush(members);
  await fixture.whenStable();
}

function buttonLabels(fixture: ComponentFixture<TeamCard>): string[] {
  const buttons = Array.from(element(fixture).querySelectorAll('li[hatch-team-member] button'));
  return buttons.map((button) => button.textContent?.trim() ?? '');
}

function type(fixture: ComponentFixture<TeamCard>, value: string): void {
  const input = element(fixture).querySelector<HTMLInputElement>('input[name=email]')!;
  input.value = value;
  input.dispatchEvent(new Event('input'));
}

function submit(fixture: ComponentFixture<TeamCard>): void {
  element(fixture).querySelector('form')!.dispatchEvent(new SubmitEvent('submit', { cancelable: true }));
}

async function click(fixture: ComponentFixture<TeamCard>, label: string): Promise<void> {
  const buttons = Array.from(element(fixture).querySelectorAll<HTMLButtonElement>('button'));
  buttons.find((button) => button.textContent?.trim() === label)!.click();
  await fixture.whenStable();
}

function element(fixture: ComponentFixture<TeamCard>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

function text(fixture: ComponentFixture<TeamCard>, selector: string): string {
  return element(fixture).querySelector(selector)?.textContent?.trim() ?? '';
}

function texts(fixture: ComponentFixture<TeamCard>, selector: string): string[] {
  const found = Array.from(element(fixture).querySelectorAll(selector));
  return found.map((node) => node.textContent?.replace(/\s+/g, ' ').trim() ?? '');
}

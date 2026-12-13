import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { WORKSPACE_HEADER, workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { ActivityItem, ActivityNumbers, BadgeName, ChecklistStepName, Progress } from './activity.models';
import { DashboardPage } from './dashboard-page';

const ACTIVITY_URL = '/api/activity';
const NUMBERS_URL = '/api/activity/numbers';
const PROGRESS_URL = '/api/progress';
const ALL_BADGES: BadgeName[] = ['NUMBER_CONNECTED', 'FIRST_BOT_LIVE', 'FIRST_MESSAGE', 'FIRST_INBOX_REPLY', 'FIRST_TEMPLATE_SENT', 'FIRST_BOT_CHAT', 'HUNDRED_MESSAGES'];
const CHECKLIST: ChecklistStepName[] = ['NUMBER_CONNECTED', 'FIRST_BOT_LIVE', 'FIRST_MESSAGE', 'FIRST_INBOX_REPLY', 'FIRST_TEMPLATE_SENT'];
const NO_NUMBERS: ActivityNumbers = { liveFlows: 0, messagesReceived: 0, runsCompleted: 0, since: '2026-12-06' };
const BUSY_WEEK: ActivityNumbers = { liveFlows: 3, messagesReceived: 1240, runsCompleted: 87, since: '2026-12-06' };

const PUBLISHED: ActivityItem = { id: 'a1', kind: 'FLOW_PUBLISHED', occurredAt: '2026-12-12T10:00:00Z', actor: { name: 'Robin Fields' }, flow: { id: 'f1', name: 'Welcome Bot' }, details: { version: 3 } };
const CONNECTED: ActivityItem = { id: 'a3', kind: 'NUMBER_CONNECTED', occurredAt: '2026-12-12T09:00:00Z', actor: null, flow: null, details: { number: '+1 555-010-0001', businessName: 'Sunny Side Bakery' } };
const FIRST_MESSAGE: ActivityItem = { id: 'a4', kind: 'FIRST_MESSAGE', occurredAt: '2026-12-12T09:30:00Z', actor: null, flow: null, details: { contactName: 'Maya' } };
const HUNDREDTH: ActivityItem = { id: 'a5', kind: 'MESSAGES_MILESTONE', occurredAt: '2026-12-12T12:00:00Z', actor: null, flow: null, details: { count: 100 } };
const TENTH_CHAT: ActivityItem = { id: 'a6', kind: 'RUNS_MILESTONE', occurredAt: '2026-12-12T13:00:00Z', actor: null, flow: { id: 'f1', name: 'Welcome Bot' }, details: { count: 10 } };
const BADGE: ActivityItem = { id: 'a7', kind: 'BADGE_EARNED', occurredAt: '2026-12-12T14:00:00Z', actor: null, flow: null, details: { badge: 'FIRST_INBOX_REPLY' } };
const JOINED: ActivityItem = { id: 'a8', kind: 'MEMBER_JOINED', occurredAt: '2026-12-13T15:00:00Z', actor: { name: 'Sam Teammate' }, flow: null, details: {} };
const TURNED_OFF: ActivityItem ={ id: 'a2', kind: 'FLOW_TURNED_OFF', occurredAt: '2026-12-12T11:00:00Z', actor: null, flow: { id: 'f2', name: null }, details: { version: 1 } };

describe('DashboardPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [DashboardPage], providers: [provideRouter([]), provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(WorkspaceService).select('workspace-1');
  });

  afterEach(() => localStorage.clear());

  it('asks for the current workspace’s feed', () => {
    TestBed.createComponent(DashboardPage);
    TestBed.tick();
    expect(http.expectOne(ACTIVITY_URL).request.headers.get(WORKSPACE_HEADER)).toBe('workspace-1');
  });

  it('shows the quiet nest with the first steps while nothing has happened', async () => {
    const fixture = await openWith([]);
    expect(text(fixture, '.empty-heading')).toContain('Your nest is quiet');
    expect(links(fixture)).toEqual(['/settings', '/flows']);
  });

  it('says who published which bot and its version', async () => {
    const fixture = await openWith([PUBLISHED]);
    expect(text(fixture, '.sentence')).toMatch(/Robin Fields\s+published\s+Welcome Bot\s+· version 3/);
    expect(text(fixture, '.avatar')).toBe('RF');
  });

  it('opens the bot in the builder from its name', async () => {
    const fixture = await openWith([PUBLISHED]);
    expect(links(fixture)).toEqual(['/flows/f1']);
  });

  it('says someone turned off a bot that’s gone, without a link', async () => {
    const fixture = await openWith([TURNED_OFF]);
    expect(text(fixture, '.sentence')).toMatch(/Someone\s+turned off\s+a bot that’s gone/);
    expect(links(fixture)).toEqual([]);
  });

  it('says which number connected, with the bird for no one', async () => {
    const fixture = await openWith([CONNECTED]);
    expect(text(fixture, '.sentence')).toBe('Sunny Side Bakery’s number +1 555-010-0001 is connected');
    expect(element(fixture).querySelector('.avatar hatch-mascot')).not.toBeNull();
  });

  it('celebrates the first customer message and who sent it', async () => {
    const fixture = await openWith([FIRST_MESSAGE]);
    expect(text(fixture, '.sentence')).toBe('Your first customer message arrived, from Maya 🎉');
    expect(tones(fixture)).toEqual(['milestone']);
  });

  it('celebrates a message milestone', async () => {
    const fixture = await openWith([HUNDREDTH, PUBLISHED]);
    expect(text(fixture, '.sentence')).toBe('Your customers have sent 100 messages 🎉');
    expect(tones(fixture)).toEqual(['milestone', 'live']);
  });

  it('celebrates the chats a bot has handled, with a link to the bot', async () => {
    const fixture = await openWith([TENTH_CHAT]);
    expect(text(fixture, '.sentence')).toBe('Welcome Bot has handled 10 chats 🎉');
    expect(tones(fixture)).toEqual(['milestone']);
    expect(links(fixture)).toEqual(['/flows/f1']);
  });

  it('shows the week’s numbers above the feed', async () => {
    const fixture = await openWith([PUBLISHED], BUSY_WEEK);
    expect(numberTiles(fixture)).toEqual(['Live bots 3', 'Messages this week 1,240', 'Chats finished this week 87']);
  });

  it('leaves the numbers out of a quiet nest', async () => {
    const fixture = await openWith([], BUSY_WEEK);
    expect(numberTiles(fixture)).toEqual([]);
  });

  it('still shows the feed when the numbers can’t be loaded', async () => {
    const fixture = TestBed.createComponent(DashboardPage);
    TestBed.tick();
    http.expectOne(ACTIVITY_URL).flush([PUBLISHED]);
    http.expectOne(NUMBERS_URL).flush(null, { status: 500, statusText: 'Server Error' });
    http.expectOne(PROGRESS_URL).flush(null, { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();
    expect(numberTiles(fixture)).toEqual([]);
    expect(tones(fixture)).toEqual(['live']);
  });

  it('says which badge was earned, as a milestone', async () => {
    const fixture = await openWith([BADGE]);
    expect(text(fixture, '.sentence')).toBe('You earned the First reply badge 🏅');
    expect(tones(fixture)).toEqual(['milestone']);
  });

  it('says who joined the team, with their initials', async () => {
    const fixture = await openWith([JOINED]);
    expect(text(fixture, '.sentence')).toBe('Sam Teammate joined the team 👋');
    expect(text(fixture, '.avatar')).toBe('ST');
  });

  it('shows the checklist with what’s done and links to what’s left', async () => {
    const fixture = await openWith([PUBLISHED], NO_NUMBERS, progressWith(['NUMBER_CONNECTED', 'FIRST_BOT_LIVE']));
    expect(text(fixture, '.count')).toBe('2 of 5 done');
    expect(element(fixture).querySelector('.bar')?.getAttribute('aria-valuenow')).toBe('2');
    expect(texts(fixture, 'li[hatch-checklist-step].done .label')).toEqual(['Connect your number', 'Hatch your first bot']);
    expect(texts(fixture, 'a.label')).toEqual(['Get your first customer message', 'Reply from the inbox', 'Send a template']);
  });

  it('leaves the checklist out once every step is done', async () => {
    const fixture = await openWith([PUBLISHED], NO_NUMBERS, progressWith(CHECKLIST));
    expect(element(fixture).querySelector('hatch-checklist-panel')).toBeNull();
    expect(element(fixture).querySelector('hatch-badge-shelf')).not.toBeNull();
  });

  it('shows earned badges with the day, and how to earn the rest', async () => {
    const fixture = await openWith([PUBLISHED], NO_NUMBERS, progressWith(['FIRST_BOT_LIVE']));
    expect(texts(fixture, '.badge.earned .badge-title')).toEqual(['First bot live']);
    expect(text(fixture, '.badge.earned .badge-detail')).toMatch(/^Earned /);
    expect(element(fixture).querySelectorAll('.badge:not(.earned)').length).toBe(6);
    expect(text(fixture, '.badge:not(.earned) .badge-detail')).toBe('Connect your WhatsApp Business number');
  });

  it('says so when the feed can’t be loaded', async () => {
    const fixture = TestBed.createComponent(DashboardPage);
    TestBed.tick();
    http.expectOne(ACTIVITY_URL).flush(null, { status: 500, statusText: 'Server Error' });
    http.expectOne(NUMBERS_URL).flush(NO_NUMBERS);
    http.expectOne(PROGRESS_URL).flush(null, { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();
    expect(text(fixture, '.error')).toContain('Couldn’t load your activity');
    expect(element(fixture).querySelector('.empty')).toBeNull();
  });
});

// Without progress, its request fails, so the side panels stay out and the older tests see only the feed
async function openWith(items: ActivityItem[], numbers: ActivityNumbers = NO_NUMBERS, progress?: Progress): Promise<ComponentFixture<DashboardPage>> {
  const fixture = TestBed.createComponent(DashboardPage);
  TestBed.tick();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne(ACTIVITY_URL).flush(items);
  http.expectOne(NUMBERS_URL).flush(numbers);
  const progressRequest = http.expectOne(PROGRESS_URL);
  if (progress) progressRequest.flush(progress);
  if (!progress) progressRequest.flush(null, { status: 500, statusText: 'Server Error' });
  await fixture.whenStable();
  return fixture;
}

function progressWith(earned: BadgeName[]): Progress {
  const badges = ALL_BADGES.map((badge) => ({ badge, earnedAt: earned.includes(badge) ? '2026-12-12T09:00:00Z' : null }));
  const checklist = CHECKLIST.map((step) => ({ step, done: earned.includes(step) }));
  return { badges, checklist };
}

function texts(fixture: ComponentFixture<DashboardPage>, selector: string): string[] {
  const found = Array.from(element(fixture).querySelectorAll(selector));
  return found.map((node) => node.textContent?.trim() ?? '');
}

function element(fixture: ComponentFixture<DashboardPage>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

function text(fixture: ComponentFixture<DashboardPage>, selector: string): string {
  return element(fixture).querySelector(selector)?.textContent?.trim() ?? '';
}

function tones(fixture: ComponentFixture<DashboardPage>): string[] {
  const items = Array.from(element(fixture).querySelectorAll('li[hatch-activity-item]'));
  return items.map((item) => item.getAttribute('data-tone') ?? '');
}

function numberTiles(fixture: ComponentFixture<DashboardPage>): string[] {
  const tiles = Array.from(element(fixture).querySelectorAll('.number'));
  return tiles.map((tile) => `${tile.querySelector('dt')?.textContent?.trim()} ${tile.querySelector('dd')?.textContent?.trim()}`);
}

function links(fixture: ComponentFixture<DashboardPage>): string[] {
  const anchors = Array.from(element(fixture).querySelectorAll('a'));
  return anchors.map((anchor) => anchor.getAttribute('href') ?? '');
}

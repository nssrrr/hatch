import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject } from 'rxjs';
import { InboxChange, LiveUpdates } from '../live/live-updates';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { InboxPage } from './inbox-page';
import { Conversation, InboxMessage } from './inbox.models';

const CONVERSATIONS_URL = '/api/inbox/conversations';
const LINA_MESSAGES_URL = '/api/inbox/conversations/c1/messages';

const QUESTION: InboxMessage = { id: 'm1', direction: 'INCOMING', type: 'text', text: 'Do you have this in green?', sentAt: '2026-12-06T10:00:00Z', status: null, failureReason: null, sender: null, sentByName: null };
const PHOTO: InboxMessage = { id: 'm2', direction: 'INCOMING', type: 'image', text: null, sentAt: '2026-12-06T10:00:00Z', status: null, failureReason: null, sender: null, sentByName: null };
const HOUR_MS = 3_600_000;
// Half an hour past five, so the countdown still says 5 hours while a test runs
const LINA: Conversation = { id: 'c1', contactWaId: '4915112345678', contactName: 'Lina Haddad', phoneNumberId: '109876543210001', replyWindowClosesAt: new Date(Date.now() + 5.5 * HOUR_MS).toISOString(), lastMessage: PHOTO };
const LINA_A_DAY_LATER: Conversation = { ...LINA, replyWindowClosesAt: new Date(Date.now() - HOUR_MS).toISOString() };

describe('InboxPage', () => {
  let http: HttpTestingController;
  // Plays the inbox socket
  let socket: Subject<InboxChange>;

  beforeEach(() => {
    socket = new Subject<InboxChange>();
    const live = { provide: LiveUpdates, useValue: { inboxChanges: () => socket } };
    TestBed.configureTestingModule({ imports: [InboxPage], providers: [provideRouter([]), provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting(), live] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(WorkspaceService).select('workspace-1');
  });

  afterEach(() => {
    vi.useRealTimers();
    localStorage.clear();
  });

  it('points to Settings while there are no chats', async () => {
    const fixture = await openWith([]);
    expect(textOf(fixture, '.empty')).toContain('No chats yet');
    expect(element(fixture).querySelector('.empty a')?.getAttribute('href')).toBe('/settings');
  });

  it('asks for the chats of the current workspace', () => {
    TestBed.createComponent(InboxPage);
    TestBed.tick();
    expect(http.expectOne(CONVERSATIONS_URL).request.headers.get('X-Workspace-Id')).toBe('workspace-1');
  });

  it('lists each chat with its contact and a preview of the last message', async () => {
    const fixture = await openWith([LINA]);
    expect(textOf(fixture, '.conversation')).toContain('Lina Haddad');
    expect(textOf(fixture, '.conversation')).toContain('📷 Photo');
  });

  it('opens a chat with its messages in order', async () => {
    const fixture = await openChatWith([QUESTION, PHOTO]);
    const bubbles = bubblesOf(fixture);
    expect(bubbles[0]).toContain('Do you have this in green?');
    expect(bubbles[1]).toContain('📷 Photo · not supported yet');
  });

  it('reloads the chats and the open chat when the socket says it changed', async () => {
    const fixture = await openChatWith([QUESTION]);
    socket.next({ kind: 'conversation', conversationId: LINA.id });
    TestBed.tick();
    http.expectOne(CONVERSATIONS_URL).flush([LINA]);
    http.expectOne(LINA_MESSAGES_URL).flush([QUESTION, PHOTO]);
    await fixture.whenStable();
    expect(bubblesOf(fixture)).toHaveLength(2);
  });

  it('reloads only the chat list when another chat changed', async () => {
    await openChatWith([QUESTION]);
    socket.next({ kind: 'conversation', conversationId: 'another-chat' });
    TestBed.tick();
    http.expectOne(CONVERSATIONS_URL);
    http.expectNone(LINA_MESSAGES_URL);
  });

  it('catches up on the open chat when the socket reopens', async () => {
    await openChatWith([QUESTION]);
    socket.next({ kind: 'catch-up' });
    TestBed.tick();
    http.expectOne(CONVERSATIONS_URL);
    http.expectOne(LINA_MESSAGES_URL);
  });

  it('shows a reply straight away while it is sending', async () => {
    const fixture = await openChatWith([QUESTION]);
    await typeReply(fixture, 'Yes, in green too!');
    const lastBubble = element(fixture).querySelector('.bubble:last-child');
    expect(lastBubble?.textContent).toContain('Yes, in green too!');
    expect(lastBubble?.querySelector('hatch-message-ticks')?.getAttribute('aria-label')).toBe('Sending');
  });

  it('sends the reply with the ID it shows it under, for the current workspace', async () => {
    const fixture = await openChatWith([QUESTION]);
    await typeReply(fixture, 'Yes, in green too!');
    const request = http.expectOne({ method: 'POST', url: LINA_MESSAGES_URL }).request;
    expect(request.body.text).toBe('Yes, in green too!');
    expect(request.body.id).toMatch(/^[0-9a-f-]{36}$/);
    expect(request.headers.get('X-Workspace-Id')).toBe('workspace-1');
  });

  it('says why a reply was not sent', async () => {
    const fixture = await openChatWith([QUESTION]);
    await typeReply(fixture, 'Sorry for the wait!');
    http.expectOne({ method: 'POST', url: LINA_MESSAGES_URL }).flush({ detail: 'It’s been more than 24 hours since this customer last wrote.' }, { status: 409, statusText: 'Conflict' });
    await fixture.whenStable();
    expect(textOf(fixture, '.bubble-failure')).toContain('Not sent: It’s been more than 24 hours since this customer last wrote.');
  });

  it('does not send an empty reply', async () => {
    const fixture = await openChatWith([QUESTION]);
    await typeReply(fixture, '   ');
    http.expectNone({ method: 'POST', url: LINA_MESSAGES_URL });
    expect(bubblesOf(fixture)).toHaveLength(1);
  });

  it('shows who sent a reply and how far it got', async () => {
    const sent: InboxMessage = { id: 'm3', direction: 'OUTGOING', type: 'text', text: 'Yes!', sentAt: '2026-12-06T10:01:00Z', status: 'SENT', failureReason: null, sender: 'AGENT', sentByName: 'Ahmad' };
    const fixture = await openChatWith([QUESTION, sent]);
    const lastBubble = element(fixture).querySelector('.bubble:last-child');
    expect(lastBubble?.querySelector('.bubble-sender')?.textContent).toBe('Ahmad');
    expect(lastBubble?.querySelector('hatch-message-ticks')?.getAttribute('aria-label')).toBe('Sent');
  });

  it('shows a bot\'s message on our side, with the bird and "Bot"', async () => {
    const answer: InboxMessage = { id: 'm3', direction: 'OUTGOING', type: 'text', text: 'Hi Lina! We\'re open 8 to 6.', sentAt: '2026-12-06T10:00:02Z', status: 'DELIVERED', failureReason: null, sender: 'BOT', sentByName: null };
    const fixture = await openChatWith([QUESTION, answer]);
    const lastBubble = element(fixture).querySelector('.bubble:last-child');
    expect(lastBubble?.classList).toContain('is-outgoing');
    expect(lastBubble?.querySelector('.bot-avatar hatch-mascot')).not.toBeNull();
    expect(lastBubble?.querySelector('.bubble-sender')?.textContent).toBe('Bot');
    expect(lastBubble?.querySelector('hatch-message-ticks')?.getAttribute('aria-label')).toBe('Delivered');
  });

  it('gives an agent\'s reply no bird', async () => {
    const sent: InboxMessage = { id: 'm3', direction: 'OUTGOING', type: 'text', text: 'Yes!', sentAt: '2026-12-06T10:01:00Z', status: 'SENT', failureReason: null, sender: 'AGENT', sentByName: 'Ahmad' };
    const fixture = await openChatWith([QUESTION, sent]);
    expect(element(fixture).querySelector('.bubble:last-child .bot-avatar')).toBeNull();
  });

  it('shows read ticks once the customer read a reply', async () => {
    const read: InboxMessage = { id: 'm3', direction: 'OUTGOING', type: 'text', text: 'Yes!', sentAt: '2026-12-06T10:01:00Z', status: 'READ', failureReason: null, sender: 'AGENT', sentByName: 'Ahmad' };
    const fixture = await openChatWith([QUESTION, read]);
    const ticks = element(fixture).querySelector('.bubble:last-child hatch-message-ticks');
    expect(ticks?.getAttribute('aria-label')).toBe('Read');
    expect(ticks?.classList).toContain('is-read');
  });

  it('shows why WhatsApp did not deliver a reply', async () => {
    const failed: InboxMessage = { id: 'm3', direction: 'OUTGOING', type: 'text', text: 'Yes!', sentAt: '2026-12-06T10:01:00Z', status: 'FAILED', failureReason: 'More than 24 hours have passed since the customer last replied.', sender: 'AGENT', sentByName: 'Ahmad' };
    const fixture = await openChatWith([QUESTION, failed]);
    const lastBubble = element(fixture).querySelector('.bubble:last-child');
    expect(lastBubble?.querySelector('.bubble-failure')?.textContent).toContain('Not sent: More than 24 hours have passed');
    expect(lastBubble?.querySelector('hatch-message-ticks')?.getAttribute('aria-label')).toBe('Not sent');
  });

  it('says how long the agent can still reply', async () => {
    const fixture = await openChatWith([QUESTION]);
    expect(textOf(fixture, '.composer-window')).toContain('Reply window: 5 hours left');
  });

  it('closes the reply box once the 24-hour window has passed, and says why', async () => {
    const fixture = await openChatWith([QUESTION], LINA_A_DAY_LATER);
    expect(element(fixture).querySelector('.composer-input')).toBeNull();
    expect(textOf(fixture, '.composer-closed')).toContain('The 24-hour window has closed');
  });

  it('keeps the chats on screen when a refresh fails', async () => {
    const fixture = await openWith([LINA]);
    socket.next({ kind: 'catch-up' });
    TestBed.tick();
    http.expectOne(CONVERSATIONS_URL).flush('Bad gateway', { status: 502, statusText: 'Bad Gateway' });
    await fixture.whenStable();
    expect(textOf(fixture, '.conversation')).toContain('Lina Haddad');
    expect(textOf(fixture, '.error')).toContain('Couldn’t refresh your chats');
  });
});

async function openWith(conversations: Conversation[]): Promise<ComponentFixture<InboxPage>> {
  const fixture = TestBed.createComponent(InboxPage);
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne(CONVERSATIONS_URL).flush(conversations);
  await fixture.whenStable();
  return fixture;
}

async function openChatWith(messages: InboxMessage[], conversation: Conversation = LINA): Promise<ComponentFixture<InboxPage>> {
  const fixture = await openWith([conversation]);
  element(fixture).querySelector<HTMLButtonElement>('.conversation')?.click();
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne(LINA_MESSAGES_URL).flush(messages);
  await fixture.whenStable();
  return fixture;
}

// Types into the reply box and presses Enter, as an agent would
async function typeReply(fixture: ComponentFixture<InboxPage>, text: string): Promise<void> {
  const box = element(fixture).querySelector<HTMLTextAreaElement>('.composer-input');
  if (!box) throw new Error('No reply box on the page');
  box.value = text;
  box.dispatchEvent(new Event('input'));
  box.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
  await fixture.whenStable();
}

function element(fixture: ComponentFixture<InboxPage>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

function textOf(fixture: ComponentFixture<InboxPage>, selector: string): string | undefined {
  return element(fixture).querySelector(selector)?.textContent ?? undefined;
}

function bubblesOf(fixture: ComponentFixture<InboxPage>): string[] {
  return Array.from(element(fixture).querySelectorAll('.bubble'), (bubble) => bubble.textContent ?? '');
}

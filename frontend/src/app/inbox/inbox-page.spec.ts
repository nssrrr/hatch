import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Subject } from 'rxjs';
import { InboxChange, LiveUpdates } from '../live/live-updates';
import { Template } from '../templates/templates.models';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { InboxPage } from './inbox-page';
import { Conversation, InboxMessage } from './inbox.models';

const CONVERSATIONS_URL = '/api/inbox/conversations';
const LINA_MESSAGES_URL = '/api/inbox/conversations/c1/messages';
const LINA_NEWEST_PAGE_URL = `${LINA_MESSAGES_URL}?limit=50`;

const QUESTION: InboxMessage = { id: 'm1', direction: 'INCOMING', type: 'text', text: 'Do you have this in green?', sentAt: '2026-12-06T10:00:00Z', status: null, failureReason: null, sender: null, sentByName: null, templateName: null, templateLanguage: null, choices: null };
const PHOTO: InboxMessage = { id: 'm2', direction: 'INCOMING', type: 'image', text: null, sentAt: '2026-12-06T10:00:00Z', status: null, failureReason: null, sender: null, sentByName: null, templateName: null, templateLanguage: null, choices: null };
const HOUR_MS = 3_600_000;
const HELLO_WORLD: Template = { id: 't1', wabaId: 'waba-bakery', name: 'hello_world', language: 'en_US', category: 'UTILITY', status: 'APPROVED', rejectedReason: null, header: null, body: 'Welcome!', bodyExamples: [], footer: null, buttons: [], syncedAt: '2026-12-10T10:00:00Z' };
const ORDER_READY: Template = { ...HELLO_WORLD, id: 't2', name: 'order_ready', header: { format: 'TEXT', text: 'Your order is ready', example: null }, body: 'Hi {{1}}, your order is ready', bodyExamples: ['Robin'], footer: 'Reply STOP to stop these messages', buttons: [{ type: 'QUICK_REPLY', text: 'On my way', url: null, phoneNumber: null }] };
const GYM_REMINDER: Template = { ...HELLO_WORLD, id: 't3', wabaId: 'waba-gym', name: 'class_reminder' };
const BAKERY_NUMBER = { id: 'a1', phoneNumberId: '109876543210001', wabaId: 'waba-bakery', displayNumber: '+1 555-010-0001', verifiedName: 'Sunny Side Bakery', connectedAt: '2026-12-01T10:00:00Z' };
const SENT_ORDER_READY: InboxMessage = { ...QUESTION, id: 'm3', direction: 'OUTGOING', type: 'template', text: 'Hi Lina, your order is ready', status: 'DELIVERED', sender: 'AGENT', sentByName: 'Ahmad', templateName: 'order_ready', templateLanguage: 'en_US', choices: null };
const TAPPED_ON_MY_WAY: InboxMessage = { ...QUESTION, id: 'm4', type: 'button', text: 'On my way' };
const BOT_BUTTONS: InboxMessage = { ...QUESTION, id: 'm5', direction: 'OUTGOING', type: 'interactive', text: 'Pick up or delivery?', status: 'READ', sender: 'BOT', choices: ['Pick up', 'Delivery'] };
const TAPPED_DELIVERY: InboxMessage = { ...QUESTION, id: 'm6', type: 'interactive', text: 'Delivery' };
// Half an hour past five, so the countdown still says 5 hours while a test runs
const LINA: Conversation = { id: 'c1', contactWaId: '4915112345678', contactName: 'Lina Haddad', phoneNumberId: '109876543210001', replyWindowClosesAt: new Date(Date.now() + 5.5 * HOUR_MS).toISOString(), lastMessage: PHOTO, handledBy: 'BOT', handedOverBy: null, handoverNote: null, handedOverAt: null, takenOverBy: null, takenOverAt: null };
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
    vi.unstubAllGlobals();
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
    http.expectOne(LINA_NEWEST_PAGE_URL).flush([QUESTION, PHOTO]);
    await fixture.whenStable();
    expect(bubblesOf(fixture)).toHaveLength(2);
  });

  it('reloads only the chat list when another chat changed', async () => {
    await openChatWith([QUESTION]);
    socket.next({ kind: 'conversation', conversationId: 'another-chat' });
    TestBed.tick();
    http.expectOne(CONVERSATIONS_URL);
    http.expectNone(LINA_NEWEST_PAGE_URL);
  });

  it('catches up on the open chat when the socket reopens', async () => {
    await openChatWith([QUESTION]);
    socket.next({ kind: 'catch-up' });
    TestBed.tick();
    http.expectOne(CONVERSATIONS_URL);
    http.expectOne(LINA_NEWEST_PAGE_URL);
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
    const sent: InboxMessage = { id: 'm3', direction: 'OUTGOING', type: 'text', text: 'Yes!', sentAt: '2026-12-06T10:01:00Z', status: 'SENT', failureReason: null, sender: 'AGENT', sentByName: 'Ahmad', templateName: null, templateLanguage: null, choices: null };
    const fixture = await openChatWith([QUESTION, sent]);
    const lastBubble = element(fixture).querySelector('.bubble:last-child');
    expect(lastBubble?.querySelector('.bubble-sender')?.textContent).toBe('Ahmad');
    expect(lastBubble?.querySelector('hatch-message-ticks')?.getAttribute('aria-label')).toBe('Sent');
  });

  it('shows a bot\'s message on our side, with the bird and "Bot"', async () => {
    const answer: InboxMessage = { id: 'm3', direction: 'OUTGOING', type: 'text', text: 'Hi Lina! We\'re open 8 to 6.', sentAt: '2026-12-06T10:00:02Z', status: 'DELIVERED', failureReason: null, sender: 'BOT', sentByName: null, templateName: null, templateLanguage: null, choices: null };
    const fixture = await openChatWith([QUESTION, answer]);
    const lastBubble = element(fixture).querySelector('.bubble:last-child');
    expect(lastBubble?.classList).toContain('is-outgoing');
    expect(lastBubble?.querySelector('.bot-avatar hatch-mascot')).not.toBeNull();
    expect(lastBubble?.querySelector('.bubble-sender')?.textContent).toBe('Bot');
    expect(lastBubble?.querySelector('hatch-message-ticks')?.getAttribute('aria-label')).toBe('Delivered');
  });

  it('gives an agent\'s reply no bird', async () => {
    const sent: InboxMessage = { id: 'm3', direction: 'OUTGOING', type: 'text', text: 'Yes!', sentAt: '2026-12-06T10:01:00Z', status: 'SENT', failureReason: null, sender: 'AGENT', sentByName: 'Ahmad', templateName: null, templateLanguage: null, choices: null };
    const fixture = await openChatWith([QUESTION, sent]);
    expect(element(fixture).querySelector('.bubble:last-child .bot-avatar')).toBeNull();
  });

  it('shows read ticks once the customer read a reply', async () => {
    const read: InboxMessage = { id: 'm3', direction: 'OUTGOING', type: 'text', text: 'Yes!', sentAt: '2026-12-06T10:01:00Z', status: 'READ', failureReason: null, sender: 'AGENT', sentByName: 'Ahmad', templateName: null, templateLanguage: null, choices: null };
    const fixture = await openChatWith([QUESTION, read]);
    const ticks = element(fixture).querySelector('.bubble:last-child hatch-message-ticks');
    expect(ticks?.getAttribute('aria-label')).toBe('Read');
    expect(ticks?.classList).toContain('is-read');
  });

  it('shows why WhatsApp did not deliver a reply', async () => {
    const failed: InboxMessage = { id: 'm3', direction: 'OUTGOING', type: 'text', text: 'Yes!', sentAt: '2026-12-06T10:01:00Z', status: 'FAILED', failureReason: 'More than 24 hours have passed since the customer last replied.', sender: 'AGENT', sentByName: 'Ahmad', templateName: null, templateLanguage: null, choices: null };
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

  it('sends a template from a chat whose window has closed, and shows it straight away', async () => {
    const fixture = await openChatWith([QUESTION], LINA_A_DAY_LATER);
    element(fixture).querySelector<HTMLButtonElement>('.composer-closed-action')?.click();
    await fixture.whenStable();
    element(fixture).querySelector<HTMLButtonElement>('.choice')?.click();
    await fixture.whenStable();
    element(fixture).querySelector('.fill')?.dispatchEvent(new SubmitEvent('submit'));
    await fixture.whenStable();
    const request = http.expectOne({ method: 'POST', url: '/api/inbox/conversations/c1/templates' }).request;
    expect(request.body).toEqual({ id: expect.stringMatching(/^[0-9a-f-]{36}$/), name: 'hello_world', language: 'en_US', headerValues: [], bodyValues: [], text: 'Welcome!' });
    expect(bubblesOf(fixture).at(-1)).toContain('Welcome!');
    expect(element(fixture).querySelector('hatch-template-picker')).toBeNull();
  });

  it('offers only the templates of the chat number’s business account', async () => {
    const fixture = await openChatWith([QUESTION], LINA_A_DAY_LATER);
    element(fixture).querySelector<HTMLButtonElement>('.composer-closed-action')?.click();
    await fixture.whenStable();
    const choices = Array.from(element(fixture).querySelectorAll('.choice-name'), (choice) => choice.textContent?.trim());
    expect(choices).toEqual(['hello_world', 'order_ready']);
  });

  it('shows a sent template as the customer sees it, with its header, footer and buttons', async () => {
    const fixture = await openChatWith([SENT_ORDER_READY]);
    expect(textOf(fixture, '.bubble-header')).toBe('Your order is ready');
    expect(textOf(fixture, '.bubble-text')).toBe('Hi Lina, your order is ready');
    expect(textOf(fixture, '.bubble-footer')).toBe('Reply STOP to stop these messages');
    expect(textOf(fixture, '.bubble-button')?.trim()).toBe('On my way');
  });

  it('shows a quick reply the customer tapped as their message, and says it was tapped', async () => {
    const fixture = await openChatWith([TAPPED_ON_MY_WAY]);
    expect(textOf(fixture, '.bubble-text')).toBe('On my way');
    expect(textOf(fixture, '.bubble-quick-reply')).toContain('Quick reply');
  });

  it('shows the bot’s buttons under its message', async () => {
    const fixture = await openChatWith([BOT_BUTTONS]);
    expect(textOf(fixture, '.bubble-text')).toBe('Pick up or delivery?');
    const buttons = fixture.nativeElement.querySelectorAll('.bubble-button');
    expect(Array.from(buttons, (button: Element) => button.textContent?.trim())).toEqual(['Pick up', 'Delivery']);
  });

  it('shows a choice the customer tapped as their message, and says it was tapped', async () => {
    const fixture = await openChatWith([TAPPED_DELIVERY]);
    expect(textOf(fixture, '.bubble-text')).toBe('Delivery');
    expect(textOf(fixture, '.bubble-quick-reply')).toContain('Tapped a choice');
  });

  it('marks a chat a bot handed to the team, in the list and above its messages', async () => {
    const handedOver: Conversation = { ...LINA, handledBy: 'TEAM', handedOverBy: 'Help Bot', handoverNote: 'Wants a person', handedOverAt: new Date().toISOString() };
    const fixture = await openChatWith([], handedOver);
    expect(textOf(fixture, '.team-mark')).toBe('Team');
    expect(textOf(fixture, '.handover-title')).toBe('Help Bot handed Lina Haddad to your team · just now');
    expect(textOf(fixture, '.handover-note')).toBe('“Wants a person”');
  });

  it('shows no team mark or banner while bots have the chat', async () => {
    const fixture = await openChatWith([]);
    expect(element(fixture).querySelector('.team-mark')).toBeNull();
    expect(element(fixture).querySelector('.handover')).toBeNull();
  });

  it('takes over a chat the bots have, and reloads the chats', async () => {
    const fixture = await openChatWith([]);
    element(fixture).querySelector<HTMLButtonElement>('.take-over')?.click();
    const request = http.expectOne({ method: 'POST', url: '/api/inbox/conversations/c1/take-over' });
    expect(request.request.headers.get('X-Workspace-Id')).toBe('workspace-1');
    request.flush(null, { status: 204, statusText: 'No Content' });
    TestBed.tick();
    http.expectOne(CONVERSATIONS_URL);
  });

  it('offers no take over while the team has the chat', async () => {
    const fixture = await openChatWith([], takenOverLina());
    expect(textOf(fixture, '.handover-title')).toBe('Ahmad took over this chat · just now');
    expect(element(fixture).querySelector('.take-over')).toBeNull();
  });

  it('hands a chat the team has back to the bots, and reloads the chats', async () => {
    const fixture = await openChatWith([], takenOverLina());
    element(fixture).querySelector<HTMLButtonElement>('.hand-back')?.click();
    http.expectOne({ method: 'POST', url: '/api/inbox/conversations/c1/hand-back' }).flush(null, { status: 204, statusText: 'No Content' });
    TestBed.tick();
    http.expectOne(CONVERSATIONS_URL);
  });

  it('says so when it cannot change who has the chat', async () => {
    const fixture = await openChatWith([]);
    element(fixture).querySelector<HTMLButtonElement>('.take-over')?.click();
    http.expectOne({ method: 'POST', url: '/api/inbox/conversations/c1/take-over' }).flush(null, { status: 503, statusText: 'Service Unavailable' });
    await fixture.whenStable();
    expect(textOf(fixture, '.error')).toContain('Couldn’t change who has this chat');
  });

  it('asks for older messages only when the newest page is full', async () => {
    const fixture = await openChatWith([QUESTION]);
    expect(element(fixture).querySelector('.older')).toBeNull();
  });

  it('loads the page before the first message when the agent scrolls to the top', async () => {
    const markerSeen = watchTheOlderMarker();
    const fixture = await openChatWith(fullPage());
    markerSeen();
    http.expectOne(`${LINA_MESSAGES_URL}?before=m-0&limit=50`).flush([QUESTION]);
    await fixture.whenStable();
    expect(bubblesOf(fixture)[0]).toContain('Do you have this in green?');
    expect(bubblesOf(fixture)).toHaveLength(51);
  });

  it('stops asking once a page reaches the start of the chat', async () => {
    const markerSeen = watchTheOlderMarker();
    const fixture = await openChatWith(fullPage());
    markerSeen();
    http.expectOne(`${LINA_MESSAGES_URL}?before=m-0&limit=50`).flush([QUESTION]);
    await fixture.whenStable();
    expect(element(fixture).querySelector('.older')).toBeNull();
  });

  it('keeps the older messages when the newest page reloads', async () => {
    const markerSeen = watchTheOlderMarker();
    const fixture = await openChatWith(fullPage());
    markerSeen();
    http.expectOne(`${LINA_MESSAGES_URL}?before=m-0&limit=50`).flush([QUESTION]);
    await fixture.whenStable();
    socket.next({ kind: 'conversation', conversationId: LINA.id });
    TestBed.tick();
    http.expectOne(CONVERSATIONS_URL).flush([LINA]);
    http.expectOne(LINA_NEWEST_PAGE_URL).flush([...fullPage().slice(1), PHOTO]);
    await fixture.whenStable();
    expect(bubblesOf(fixture)).toHaveLength(52);
    expect(bubblesOf(fixture)[0]).toContain('Do you have this in green?');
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
  const http = TestBed.inject(HttpTestingController);
  http.expectOne(CONVERSATIONS_URL).flush(conversations);
  http.expectOne('/api/templates').flush([HELLO_WORLD, ORDER_READY, GYM_REMINDER]);
  http.expectOne('/api/whatsapp/accounts').flush([BAKERY_NUMBER]);
  await fixture.whenStable();
  return fixture;
}

async function openChatWith(messages: InboxMessage[], conversation: Conversation = LINA): Promise<ComponentFixture<InboxPage>> {
  const fixture = await openWith([conversation]);
  element(fixture).querySelector<HTMLButtonElement>('.conversation')?.click();
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne(LINA_NEWEST_PAGE_URL).flush(messages);
  await fixture.whenStable();
  return fixture;
}

// The newest page of a long chat: 50 messages, m-0 the oldest
function fullPage(): InboxMessage[] {
  return Array.from({ length: 50 }, (_, index) => ({ ...QUESTION, id: `m-${index}`, text: `Message ${index}` }));
}

// jsdom has no IntersectionObserver. This one hands back a function that plays the marker scrolling into view.
function watchTheOlderMarker(): () => void {
  const callbacks: IntersectionObserverCallback[] = [];
  vi.stubGlobal('IntersectionObserver', class {
    constructor(callback: IntersectionObserverCallback) {
      callbacks.push(callback);
    }
    observe(): void {}
    disconnect(): void {}
  });
  return () => callbacks.at(-1)?.([{ isIntersecting: true } as IntersectionObserverEntry], {} as IntersectionObserver);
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

function takenOverLina(): Conversation {
  return { ...LINA, handledBy: 'TEAM', takenOverBy: 'Ahmad', takenOverAt: new Date().toISOString() };
}

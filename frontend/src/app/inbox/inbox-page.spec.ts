import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { INBOX_REFRESH_MS, InboxPage } from './inbox-page';
import { Conversation, InboxMessage } from './inbox.models';

const CONVERSATIONS_URL = '/api/inbox/conversations';
const LINA_MESSAGES_URL = '/api/inbox/conversations/c1/messages';

const QUESTION: InboxMessage = { id: 'm1', direction: 'INCOMING', type: 'text', text: 'Do you have this in green?', sentAt: '2026-12-06T10:00:00Z' };
const PHOTO: InboxMessage = { id: 'm2', direction: 'INCOMING', type: 'image', text: null, sentAt: '2026-12-06T10:00:00Z' };
const LINA: Conversation = { id: 'c1', contactWaId: '4915112345678', contactName: 'Lina Haddad', phoneNumberId: '109876543210001', lastMessage: PHOTO };

describe('InboxPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [InboxPage], providers: [provideRouter([]), provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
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

  it('checks for new chats and messages every few seconds', async () => {
    vi.useFakeTimers({ toFake: ['setInterval'] });
    const fixture = await openChatWith([QUESTION]);
    vi.advanceTimersByTime(INBOX_REFRESH_MS);
    TestBed.tick();
    http.expectOne(CONVERSATIONS_URL).flush([LINA]);
    http.expectOne(LINA_MESSAGES_URL).flush([QUESTION, PHOTO]);
    await fixture.whenStable();
    expect(bubblesOf(fixture)).toHaveLength(2);
  });

  it('keeps the chats on screen when a refresh fails', async () => {
    vi.useFakeTimers({ toFake: ['setInterval'] });
    const fixture = await openWith([LINA]);
    vi.advanceTimersByTime(INBOX_REFRESH_MS);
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

async function openChatWith(messages: InboxMessage[]): Promise<ComponentFixture<InboxPage>> {
  const fixture = await openWith([LINA]);
  element(fixture).querySelector<HTMLButtonElement>('.conversation')?.click();
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne(LINA_MESSAGES_URL).flush(messages);
  await fixture.whenStable();
  return fixture;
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

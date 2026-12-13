import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { WhatsAppAccount } from '../settings/whatsapp-account.models';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { TemplatesPage } from './templates-page';
import { Template } from './templates.models';

const ACCOUNTS_URL = '/api/whatsapp/accounts';
const TEMPLATES_URL = '/api/templates';
const SYNC_URL = '/api/templates/sync';

const TEST_NUMBER: WhatsAppAccount = { id: 'a1', phoneNumberId: '100000000000002', wabaId: '200000000000001', displayNumber: '+1 555-000-1111', verifiedName: 'Hatch Test', connectedAt: '2026-12-03T10:00:00Z' };
const BAKERY_NUMBER: WhatsAppAccount = { id: 'a2', phoneNumberId: '100000000000003', wabaId: '200000000000009', displayNumber: '+1 555-010-0001', verifiedName: 'Sunny Side Bakery', connectedAt: '2026-12-04T10:00:00Z' };

const ORDER_READY: Template = { id: 't1', wabaId: '200000000000001', name: 'order_ready', language: 'en_US', category: 'UTILITY', status: 'APPROVED', rejectedReason: null, header: null, body: 'Hi {{1}}, your order is ready', bodyExamples: [], footer: null, buttons: [], syncedAt: '2026-12-09T10:00:00Z' };
const PENDING_OFFER: Template = { ...ORDER_READY, id: 't3', name: 'weekend_offer', status: 'PENDING', category: 'MARKETING', header: { format: 'IMAGE', text: null, example: null }, body: 'This weekend only: {{1}} off', bodyExamples: ['20%'], buttons: [{ type: 'URL', text: 'See the menu', url: 'https://example.com/menu', phoneNumber: null }] };
const REJECTED_BREAD: Template = { ...ORDER_READY, id: 't2', name: 'free_bread', status: 'REJECTED', rejectedReason: 'PROMOTIONAL', body: 'Free bread!' };

describe('TemplatesPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [TemplatesPage], providers: [provideRouter([]), provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(WorkspaceService).select('workspace-1');
  });

  afterEach(() => localStorage.clear());

  it('sends you to Settings while no number is connected', async () => {
    const fixture = await openWith([], []);
    expect(element(fixture).querySelector('.empty-link')?.getAttribute('href')).toBe('/settings');
    expect(syncButton(fixture)).toBeNull();
  });

  it('offers a sync while a number is connected but no templates are here', async () => {
    const fixture = await openWith([TEST_NUMBER], []);
    expect(element(fixture).querySelector('.empty-heading')?.textContent).toContain('No templates here yet');
    expect(syncButton(fixture)?.textContent).toContain('Sync now');
  });

  it('shows each template with its status and body', async () => {
    const fixture = await openWith([TEST_NUMBER], [ORDER_READY, { ...ORDER_READY, id: 't2', name: 'free_bread', status: 'REJECTED', rejectedReason: 'PROMOTIONAL' }]);
    const cards = element(fixture).querySelectorAll('.template-card');
    expect(cards[0].textContent).toContain('order_ready');
    expect(cards[0].textContent).toContain('Approved');
    expect(cards[0].textContent).toContain('Hi {{1}}, your order is ready');
    expect(cards[1].querySelector('.pill')?.getAttribute('data-tone')).toBe('bad');
  });

  it('previews a template as the customer gets it, with each variable’s example', async () => {
    const fixture = await openWith([TEST_NUMBER], [PENDING_OFFER]);
    const preview = element(fixture).querySelector('hatch-template-preview')!;
    expect(preview.querySelector('.media')?.textContent).toContain('Image');
    expect(preview.querySelector('.body')?.textContent).toBe('This weekend only: 20% off');
    expect(preview.querySelector('.variable')?.textContent).toBe('20%');
    expect(preview.querySelector('.button')?.getAttribute('title')).toBe('Opens https://example.com/menu');
  });

  it('says why Meta rejected a template', async () => {
    const fixture = await openWith([TEST_NUMBER], [ORDER_READY, REJECTED_BREAD]);
    expect(element(fixture).querySelectorAll('.rejection').length).toBe(1);
    expect(element(fixture).querySelector('.rejection')?.textContent).toContain('reads like marketing');
  });

  it('filters by status, with a count on each filter', async () => {
    const fixture = await openWith([TEST_NUMBER], [ORDER_READY, REJECTED_BREAD, PENDING_OFFER]);
    const filters = [...element(fixture).querySelectorAll<HTMLButtonElement>('.filter')];
    expect(filters.map((filter) => filter.textContent?.replace(/\s+/g, ' ').trim())).toEqual(['All 3', 'Ready 1', 'In review 1', 'Rejected 1']);
    filters[2].click();
    await fixture.whenStable();
    expect(names(fixture)).toEqual(['weekend_offer']);
    expect(filters[2].getAttribute('aria-pressed')).toBe('true');
  });

  it('says when nothing matches a filter', async () => {
    const fixture = await openWith([TEST_NUMBER], [ORDER_READY]);
    element(fixture).querySelectorAll<HTMLButtonElement>('.filter')[3].click();
    await fixture.whenStable();
    expect(names(fixture)).toEqual([]);
    expect(element(fixture).querySelector('.none-here')).not.toBeNull();
  });

  it('says how long ago the templates were synced', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-09T10:05:00Z'));
    const fixture = await openWith([TEST_NUMBER], [ORDER_READY]);
    expect(element(fixture).querySelector('.synced-ago')?.textContent).toContain('Synced 5 min ago');
    vi.useRealTimers();
  });

  it('syncs on request, says what changed and shows the synced templates', async () => {
    const fixture = await openWith([TEST_NUMBER], []);
    syncButton(fixture)!.click();
    http.expectOne({ method: 'POST', url: SYNC_URL }).flush({ added: 1, updated: 0, removed: 0, refused: [] });
    TestBed.tick();
    http.expectOne({ method: 'GET', url: TEMPLATES_URL }).flush([ORDER_READY]);
    await fixture.whenStable();
    expect(element(fixture).querySelector('.sync-summary')?.textContent).toContain('Fresh from WhatsApp: 1 new.');
    expect(element(fixture).querySelector('.template-card')?.textContent).toContain('order_ready');
  });

  it('says everything is up to date when nothing changed', async () => {
    const fixture = await openWith([TEST_NUMBER], [ORDER_READY]);
    syncButton(fixture)!.click();
    http.expectOne({ method: 'POST', url: SYNC_URL }).flush({ added: 0, updated: 0, removed: 0, refused: [] });
    TestBed.tick();
    http.expectOne({ method: 'GET', url: TEMPLATES_URL }).flush([ORDER_READY]);
    await fixture.whenStable();
    expect(element(fixture).querySelector('.sync-summary')?.textContent).toContain('All up to date');
  });

  it('names the number Meta refused, and why, next to what the other accounts brought in', async () => {
    const fixture = await openWith([TEST_NUMBER, BAKERY_NUMBER], []);
    syncButton(fixture)!.click();
    http.expectOne({ method: 'POST', url: SYNC_URL }).flush({ added: 1, updated: 0, removed: 0, refused: [{ wabaId: BAKERY_NUMBER.wabaId, reason: 'Malformed access token' }] });
    TestBed.tick();
    http.expectOne({ method: 'GET', url: TEMPLATES_URL }).flush([ORDER_READY]);
    await fixture.whenStable();
    expect(element(fixture).querySelector('.sync-summary')?.textContent).toContain('Fresh from WhatsApp: 1 new.');
    expect(element(fixture).querySelector('.error')?.textContent).toContain("Meta wouldn't share the templates of +1 555-010-0001 (Sunny Side Bakery): Malformed access token. If its access token has expired");
  });

  it('never says all is up to date when Meta refused the only account', async () => {
    const fixture = await openWith([TEST_NUMBER], [ORDER_READY]);
    syncButton(fixture)!.click();
    http.expectOne({ method: 'POST', url: SYNC_URL }).flush({ added: 0, updated: 0, removed: 0, refused: [{ wabaId: TEST_NUMBER.wabaId, reason: 'Session has expired.' }] });
    TestBed.tick();
    http.expectOne({ method: 'GET', url: TEMPLATES_URL }).flush([ORDER_READY]);
    await fixture.whenStable();
    expect(element(fixture).querySelector('.sync-summary')).toBeNull();
    expect(element(fixture).querySelector('.error')?.textContent).toContain('+1 555-000-1111 (Hatch Test): Session has expired. If');
  });

  it('shows why when the sync fails as a whole', async () => {
    const fixture = await openWith([TEST_NUMBER], []);
    syncButton(fixture)!.click();
    const detail = "Couldn't reach Meta just now. Try again in a minute.";
    http.expectOne({ method: 'POST', url: SYNC_URL }).flush({ detail }, { status: 502, statusText: 'Bad Gateway' });
    await fixture.whenStable();
    expect(element(fixture).querySelector('.error')?.textContent).toContain(detail);
    expect(syncButton(fixture)?.disabled).toBe(false);
  });
});

async function openWith(accounts: WhatsAppAccount[], templates: Template[]): Promise<ComponentFixture<TemplatesPage>> {
  const fixture = TestBed.createComponent(TemplatesPage);
  TestBed.tick();
  const http = TestBed.inject(HttpTestingController);
  http.expectOne(TEMPLATES_URL).flush(templates);
  http.expectOne(ACCOUNTS_URL).flush(accounts);
  await fixture.whenStable();
  return fixture;
}

function names(fixture: ComponentFixture<TemplatesPage>): string[] {
  return [...element(fixture).querySelectorAll('.template-name')].map((name) => name.textContent ?? '');
}

function syncButton(fixture: ComponentFixture<TemplatesPage>): HTMLButtonElement | null {
  return element(fixture).querySelector<HTMLButtonElement>('.page-head button');
}

function element(fixture: ComponentFixture<TemplatesPage>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

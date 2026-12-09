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

const ORDER_READY: Template = { id: 't1', wabaId: '200000000000001', name: 'order_ready', language: 'en_US', category: 'UTILITY', status: 'APPROVED', rejectedReason: null, header: null, body: 'Hi {{1}}, your order is ready', footer: null, buttons: [], syncedAt: '2026-12-09T10:00:00Z' };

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

  it('syncs on request, says what changed and shows the synced templates', async () => {
    const fixture = await openWith([TEST_NUMBER], []);
    syncButton(fixture)!.click();
    http.expectOne({ method: 'POST', url: SYNC_URL }).flush({ added: 1, updated: 0, removed: 0 });
    TestBed.tick();
    http.expectOne({ method: 'GET', url: TEMPLATES_URL }).flush([ORDER_READY]);
    await fixture.whenStable();
    expect(element(fixture).querySelector('.sync-summary')?.textContent).toContain('Synced: 1 new.');
    expect(element(fixture).querySelector('.template-card')?.textContent).toContain('order_ready');
  });

  it('says everything is up to date when nothing changed', async () => {
    const fixture = await openWith([TEST_NUMBER], [ORDER_READY]);
    syncButton(fixture)!.click();
    http.expectOne({ method: 'POST', url: SYNC_URL }).flush({ added: 0, updated: 0, removed: 0 });
    TestBed.tick();
    http.expectOne({ method: 'GET', url: TEMPLATES_URL }).flush([ORDER_READY]);
    await fixture.whenStable();
    expect(element(fixture).querySelector('.sync-summary')?.textContent).toContain('All up to date');
  });

  it('shows why when Meta refuses to share the templates', async () => {
    const fixture = await openWith([TEST_NUMBER], []);
    syncButton(fixture)!.click();
    const detail = "Meta wouldn't share your templates: Error validating access token";
    http.expectOne({ method: 'POST', url: SYNC_URL }).flush({ detail }, { status: 400, statusText: 'Bad Request' });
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

function syncButton(fixture: ComponentFixture<TemplatesPage>): HTMLButtonElement | null {
  return element(fixture).querySelector<HTMLButtonElement>('.page-head button');
}

function element(fixture: ComponentFixture<TemplatesPage>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

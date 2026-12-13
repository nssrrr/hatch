import { provideRouter } from '@angular/router';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { SettingsPage } from './settings-page';
import { WhatsAppAccount } from './whatsapp-account.models';

const ACCOUNTS_URL = '/api/whatsapp/accounts';
// The webhook secret card on the same page (webhook-secret-card.spec covers it)
const SECRET_URL = '/api/connections/webhook-secret';
// And the Team card (team-card.spec covers it)
const MEMBERS_URL = '/api/workspaces/members';
const INVITES_URL = '/api/workspaces/invites';

const TEST_NUMBER: WhatsAppAccount = { id: 'a1', phoneNumberId: '100000000000002', wabaId: '200000000000001', displayNumber: '+1 555-000-1111', verifiedName: 'Hatch Test', connectedAt: '2026-12-03T10:00:00Z' };

describe('SettingsPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [SettingsPage], providers: [provideRouter([]), provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(WorkspaceService).select('workspace-1');
  });

  afterEach(() => localStorage.clear());

  it('offers the connect form while no number is connected', async () => {
    const fixture = await openWith([]);
    expect(element(fixture).querySelector('form')).not.toBeNull();
  });

  it('lists connected numbers instead of the form', async () => {
    const fixture = await openWith([TEST_NUMBER]);
    expect(element(fixture).querySelector('.number-card')?.textContent).toContain('+1 555-000-1111');
    expect(element(fixture).querySelector('form')).toBeNull();
  });

  it('asks for the numbers of the current workspace, and again when the workspace changes', async () => {
    await openWith([]);
    TestBed.inject(WorkspaceService).select('workspace-2');
    TestBed.tick();
    const request = http.expectOne(ACCOUNTS_URL);
    expect(request.request.headers.get('X-Workspace-Id')).toBe('workspace-2');
  });

  it('sends the details to the connector and celebrates the connected number', async () => {
    const fixture = await openWith([]);
    fillIn(fixture, ' 100000000000002 ', '200000000000001', 'EAAG-token');
    submit(fixture);
    const connect = http.expectOne({ method: 'POST', url: ACCOUNTS_URL });
    expect(connect.request.body).toEqual({ phoneNumberId: '100000000000002', wabaId: '200000000000001', accessToken: 'EAAG-token' });
    connect.flush(TEST_NUMBER);
    TestBed.tick();
    http.expectOne({ method: 'GET', url: ACCOUNTS_URL }).flush([TEST_NUMBER]);
    await fixture.whenStable();
    expect(element(fixture).querySelector('.celebration')?.textContent).toContain('+1 555-000-1111');
  });

  it('shows what went wrong when Meta refuses the details', async () => {
    const fixture = await openWith([]);
    fillIn(fixture, '100000000000002', '200000000000001', 'expired-token');
    submit(fixture);
    const detail = "Meta didn't accept these details: Invalid OAuth access token";
    http.expectOne({ method: 'POST', url: ACCOUNTS_URL }).flush({ detail }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(element(fixture).querySelector('.error')?.textContent).toContain(detail);
  });

  it('keeps connect disabled and says why while an ID has more than digits', async () => {
    const fixture = await openWith([]);
    fillIn(fixture, 'my phone', '200000000000001', 'EAAG-token');
    await fixture.whenStable();
    expect(element(fixture).querySelector('.field-warning')).not.toBeNull();
    expect(element(fixture).querySelector<HTMLButtonElement>('button[type=submit]')?.disabled).toBe(true);
  });
});

async function openWith(accounts: WhatsAppAccount[]): Promise<ComponentFixture<SettingsPage>> {
  const fixture = TestBed.createComponent(SettingsPage);
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne(ACCOUNTS_URL).flush(accounts);
  TestBed.inject(HttpTestingController).expectOne(SECRET_URL).flush({ secret: 'whsec_test', madeAt: '2026-12-12T10:00:00Z' });
  TestBed.inject(HttpTestingController).expectOne(MEMBERS_URL).flush([]);
  TestBed.inject(HttpTestingController).expectOne(INVITES_URL).flush([]);
  await fixture.whenStable();
  return fixture;
}

function fillIn(fixture: ComponentFixture<SettingsPage>, phoneNumberId: string, wabaId: string, accessToken: string): void {
  type(fixture, 'phoneNumberId', phoneNumberId);
  type(fixture, 'wabaId', wabaId);
  type(fixture, 'accessToken', accessToken);
}

function type(fixture: ComponentFixture<SettingsPage>, name: string, value: string): void {
  const input = element(fixture).querySelector<HTMLInputElement>(`input[name=${name}]`)!;
  input.value = value;
  input.dispatchEvent(new Event('input'));
}

function submit(fixture: ComponentFixture<SettingsPage>): void {
  element(fixture).querySelector('form')!.dispatchEvent(new SubmitEvent('submit', { cancelable: true }));
}

function element(fixture: ComponentFixture<SettingsPage>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { WebhookSecretCard } from './webhook-secret-card';
import { WebhookSecret } from './webhook-secret.models';

const SECRET_URL = '/api/connections/webhook-secret';
const SECRET: WebhookSecret = { secret: 'whsec_first', madeAt: '2026-12-12T10:00:00Z' };
const ROTATED: WebhookSecret = { secret: 'whsec_second', madeAt: '2026-12-12T11:00:00Z' };

describe('WebhookSecretCard', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [WebhookSecretCard], providers: [provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(WorkspaceService).select('workspace-1');
  });

  afterEach(() => localStorage.clear());

  it('asks for the current workspace’s secret', () => {
    TestBed.createComponent(WebhookSecretCard);
    TestBed.tick();
    expect(http.expectOne(SECRET_URL).request.headers.get('X-Workspace-Id')).toBe('workspace-1');
  });

  it('keeps the secret hidden until asked', async () => {
    const fixture = await open();
    expect(text(fixture, '.secret')).not.toContain('whsec_first');
    button(fixture, 'Show').click();
    await fixture.whenStable();
    expect(text(fixture, '.secret')).toBe('whsec_first');
  });

  it('copies the secret without showing it', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
    const fixture = await open();
    button(fixture, 'Copy').click();
    await fixture.whenStable();
    expect(writeText).toHaveBeenCalledWith('whsec_first');
    expect(button(fixture, 'Copied')).toBeDefined();
    expect(text(fixture, '.secret')).not.toContain('whsec_first');
  });

  it('says what rotating does before it rotates', async () => {
    const fixture = await open();
    button(fixture, 'Rotate secret').click();
    await fixture.whenStable();
    expect(text(fixture, '#rotate-warning')).toContain('refuse them until you paste it in');
    http.expectNone(SECRET_URL + '/rotate');
  });

  it('keeps the secret when asked to', async () => {
    const fixture = await open();
    button(fixture, 'Rotate secret').click();
    await fixture.whenStable();
    button(fixture, 'Keep this one').click();
    await fixture.whenStable();
    expect(element(fixture).querySelector('#rotate-warning')).toBeNull();
    http.expectNone(SECRET_URL + '/rotate');
  });

  it('shows the new secret once rotated', async () => {
    const fixture = await open();
    button(fixture, 'Rotate secret').click();
    await fixture.whenStable();
    button(fixture, 'Yes, rotate it').click();
    http.expectOne({ method: 'POST', url: SECRET_URL + '/rotate' }).flush(ROTATED);
    await fixture.whenStable();
    expect(text(fixture, '.secret')).toBe('whsec_second');
    expect(text(fixture, '.notice')).toContain('New secret made');
  });

  it('keeps the old secret when rotating fails', async () => {
    const fixture = await open();
    button(fixture, 'Rotate secret').click();
    await fixture.whenStable();
    button(fixture, 'Yes, rotate it').click();
    http.expectOne(SECRET_URL + '/rotate').flush(null, { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();
    expect(text(fixture, '.error')).toContain('The old one still works');
    button(fixture, 'Show').click();
    await fixture.whenStable();
    expect(text(fixture, '.secret')).toBe('whsec_first');
  });
});

async function open(): Promise<ComponentFixture<WebhookSecretCard>> {
  const fixture = TestBed.createComponent(WebhookSecretCard);
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne(SECRET_URL).flush(SECRET);
  await fixture.whenStable();
  return fixture;
}

function element(fixture: ComponentFixture<WebhookSecretCard>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

function text(fixture: ComponentFixture<WebhookSecretCard>, selector: string): string {
  return element(fixture).querySelector(selector)?.textContent?.trim() ?? '';
}

function button(fixture: ComponentFixture<WebhookSecretCard>, label: string): HTMLButtonElement {
  const buttons = [...element(fixture).querySelectorAll<HTMLButtonElement>('button')];
  return buttons.find((candidate) => candidate.textContent?.trim() === label)!;
}

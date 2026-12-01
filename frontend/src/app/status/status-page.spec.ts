import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { StatusPage } from './status-page';
import { CHECK_TIMEOUT_MS } from './status.service';

describe('StatusPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [StatusPage], providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  it('says everything is running when every part answers UP', async () => {
    const fixture = TestBed.createComponent(StatusPage);
    answerRemaining(http, { status: 'UP' });
    await fixture.whenStable();
    expect(summaryOf(fixture)).toBe("Everything's running.");
  });

  it('counts the parts that are not responding', async () => {
    const fixture = TestBed.createComponent(StatusPage);
    http.expectOne('/api/status/engine').flush({ status: 'DOWN' }, { status: 503, statusText: 'Service Unavailable' });
    answerRemaining(http, { status: 'UP' });
    await fixture.whenStable();
    expect(summaryOf(fixture)).toBe("1 of 5 parts aren't responding.");
  });

  it('shows a part as not responding when the gateway cannot reach it', async () => {
    const fixture = TestBed.createComponent(StatusPage);
    http.expectOne('/api/status/inbox').flush('Bad gateway', { status: 502, statusText: 'Bad Gateway' });
    answerRemaining(http, { status: 'UP' });
    await fixture.whenStable();
    expect(stateOf(fixture, 'Inbox')).toBe('down');
  });

  it('shows a part as not responding when it takes too long to answer', async () => {
    vi.useFakeTimers();
    const fixture = TestBed.createComponent(StatusPage);
    answerAllExcept(http, '/api/status/platform', { status: 'UP' });
    vi.advanceTimersByTime(CHECK_TIMEOUT_MS);
    vi.useRealTimers();
    await fixture.whenStable();
    expect(stateOf(fixture, 'Platform')).toBe('down');
  });
});

function answerRemaining(http: HttpTestingController, body: object): void {
  for (const request of http.match(() => true)) request.flush(body);
}

function answerAllExcept(http: HttpTestingController, slowUrl: string, body: object): void {
  for (const request of http.match((pending) => pending.url !== slowUrl)) request.flush(body);
}

function summaryOf(fixture: ComponentFixture<StatusPage>): string | undefined {
  const element = fixture.nativeElement as HTMLElement;
  return element.querySelector('.summary')?.textContent?.trim();
}

function stateOf(fixture: ComponentFixture<StatusPage>, name: string): string | null | undefined {
  const items = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('.nest-item'));
  const item = items.find((candidate) => candidate.querySelector('.nest-name')?.textContent?.trim() === name);
  return item?.getAttribute('data-state');
}

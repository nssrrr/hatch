import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { routes } from './app.routes';

describe('Routes', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideRouter(routes), provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
  });

  it('let anyone open the status page without signing in', async () => {
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/status');
    http.expectNone('/api/me');
  });

  it.each(['/dashboard', '/flows', '/inbox', '/templates', '/settings', '/join'])('check who is signed in before opening %s', async (url) => {
    const harness = await RouterTestingHarness.create();
    void harness.navigateByUrl(url);
    await vi.waitFor(() => http.expectOne('/api/me'));
  });
});

describe('Route data', () => {
  it('collapses the sidebar in the flow builder', () => {
    const guarded = routes.find((route) => route.path === '' && route.children);
    const builder = guarded?.children?.find((route) => route.path === 'flows/:id');
    expect(builder?.data?.['collapseSidebar']).toBe(true);
  });
});

import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { Flow, FlowSummary } from './flow.models';
import { FlowsPage } from './flows-page';

const FLOWS_URL = '/api/flows';

const WELCOME_BOT: FlowSummary = { id: 'f1', name: 'Welcome Bot', live: false, liveVersion: null, updatedAt: '2026-12-10T09:30:00Z' };

const HATCHED: Flow = { id: 'f2', name: 'Order Bot', definition: { nodes: [{ id: 'trigger', type: 'trigger', position: { x: 80, y: 160 }, keywords: [] }], edges: [] }, liveVersion: null, updatedAt: '2026-12-10T10:00:00Z' };

describe('FlowsPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [FlowsPage], providers: [provideRouter([]), provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(WorkspaceService).select('workspace-1');
  });

  afterEach(() => localStorage.clear());

  it('shows the egg while no bot has been hatched', async () => {
    const fixture = await openWith([]);
    expect(element(fixture).querySelector('.empty-heading')?.textContent).toContain('No bots hatched yet');
    expect(element(fixture).querySelector('.empty-action')?.textContent).toContain('Hatch your first bot');
  });

  it('shows each bot as a card that opens the builder', async () => {
    const fixture = await openWith([WELCOME_BOT]);
    const card = element(fixture).querySelector('.flow-card');
    expect(card?.textContent).toContain('Welcome Bot');
    expect(card?.querySelector('.pill')?.textContent).toContain('Draft');
    expect(card?.getAttribute('href')).toBe('/flows/f1');
  });

  it('hatches a bot with the name given and opens it in the builder', async () => {
    const fixture = await openWith([WELCOME_BOT]);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    await hatch(fixture, 'Order Bot');
    const request = http.expectOne({ method: 'POST', url: FLOWS_URL });
    expect(request.request.body).toEqual({ name: 'Order Bot' });
    request.flush(HATCHED);
    expect(navigate).toHaveBeenCalledWith(['/flows', 'f2']);
  });

  it('says why a bot could not be hatched', async () => {
    const fixture = await openWith([]);
    await hatch(fixture, ' ');
    http.expectOne({ method: 'POST', url: FLOWS_URL }).flush({ detail: 'Give your bot a name.' }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    expect(element(fixture).querySelector('.hatch-form .error')?.textContent).toContain('Give your bot a name.');
  });
});

async function openWith(flows: FlowSummary[]): Promise<ComponentFixture<FlowsPage>> {
  const fixture = TestBed.createComponent(FlowsPage);
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne(FLOWS_URL).flush(flows);
  await fixture.whenStable();
  return fixture;
}

async function hatch(fixture: ComponentFixture<FlowsPage>, name: string): Promise<void> {
  const start = element(fixture).querySelector<HTMLButtonElement>('.page-head button, .empty-action');
  start!.click();
  await fixture.whenStable();
  element(fixture).querySelector<HTMLInputElement>('.hatch-input')!.value = name;
  element(fixture).querySelector<HTMLFormElement>('.hatch-form')!.dispatchEvent(new Event('submit'));
}

function element(fixture: ComponentFixture<FlowsPage>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { AUTOSAVE_DELAY_MS } from './draft-autosave';
import { FlowBuilderPage } from './flow-builder-page';
import { Flow, FlowProblem, PublishRefusal, SaveFlowRequest } from './flow.models';

const FLOW_URL = '/api/flows/f1';
const PUBLISH_URL = `${FLOW_URL}/publish`;

const WELCOME_BOT: Flow = {
  id: 'f1',
  name: 'Welcome Bot',
  definition: {
    nodes: [
      { id: 'trigger', type: 'trigger', position: { x: 80, y: 160 }, keywords: [{ text: 'hi', match: 'EXACT' }] },
      { id: 'greeting', type: 'sendMessage', position: { x: 420, y: 160 }, text: 'Hi {{contact.name}}!' },
    ],
    edges: [{ id: 'e1', from: 'trigger', port: 'next', to: 'greeting' }],
  },
  liveVersion: null,
  updatedAt: '2026-12-10T09:30:00Z',
};

describe('FlowBuilderPage', () => {
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [FlowBuilderPage], providers: [provideRouter([]), provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    TestBed.inject(WorkspaceService).select('workspace-1');
  });

  afterEach(() => {
    vi.useRealTimers();
    localStorage.clear();
  });

  it('opens the bot with its steps and the line between them', async () => {
    const fixture = await open(WELCOME_BOT);
    const cards = element(fixture).querySelectorAll('hatch-flow-node-card');
    expect(cards).toHaveLength(2);
    expect(cards[0].textContent).toContain('hi');
    expect(cards[1].textContent).toContain('Hi {{contact.name}}!');
    expect(element(fixture).querySelectorAll('.line-stroke')).toHaveLength(1);
    expect(element(fixture).querySelector<HTMLInputElement>('.name-input')?.value).toBe('Welcome Bot');
  });

  it('saves a change once the builder has been quiet for a moment', async () => {
    const fixture = await open(WELCOME_BOT);
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    type(element(fixture).querySelector<HTMLInputElement>('.name-input')!, 'Hello Bot');
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS - 1);
    http.expectNone({ method: 'PUT', url: FLOW_URL });
    vi.advanceTimersByTime(1);
    const save = http.expectOne({ method: 'PUT', url: FLOW_URL });
    expect((save.request.body as SaveFlowRequest).name).toBe('Hello Bot');
    expect((save.request.body as SaveFlowRequest).definition.edges).toHaveLength(1);
  });

  it('adds a step from the palette, selects it and saves it', async () => {
    const fixture = await open(WELCOME_BOT);
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    element(fixture).querySelector<HTMLButtonElement>('.kind')!.click();
    fixture.detectChanges();
    expect(element(fixture).querySelectorAll('hatch-flow-node-card')).toHaveLength(3);
    expect(element(fixture).querySelector('.inspector-title')?.textContent).toContain('Send message');
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS);
    const saved = http.expectOne({ method: 'PUT', url: FLOW_URL }).request.body as SaveFlowRequest;
    expect(saved.definition.nodes.map((node) => node.type)).toEqual(['trigger', 'sendMessage', 'sendMessage']);
  });

  it('sends changes made during a save once that save is back', async () => {
    const fixture = await open(WELCOME_BOT);
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    const name = element(fixture).querySelector<HTMLInputElement>('.name-input')!;
    type(name, 'First');
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS);
    const first = http.expectOne({ method: 'PUT', url: FLOW_URL });
    type(name, 'Second');
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS);
    http.expectNone({ method: 'PUT', url: FLOW_URL });
    first.flush(WELCOME_BOT);
    expect((http.expectOne({ method: 'PUT', url: FLOW_URL }).request.body as SaveFlowRequest).name).toBe('Second');
  });

  it('says why a save failed', async () => {
    const fixture = await open(WELCOME_BOT);
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    type(element(fixture).querySelector<HTMLInputElement>('.name-input')!, '');
    vi.advanceTimersByTime(AUTOSAVE_DELAY_MS);
    http.expectOne({ method: 'PUT', url: FLOW_URL }).flush({ detail: 'Give your bot a name.' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    expect(element(fixture).querySelector('.save-error')?.textContent).toContain('Give your bot a name.');
    expect(element(fixture).querySelector('.save-state')?.textContent).toContain('Not saved');
  });

  it('publishes the bot and shows it as live', async () => {
    const fixture = await open(WELCOME_BOT);
    clickPublish(fixture);
    http.expectOne({ method: 'POST', url: PUBLISH_URL }).flush({ version: 1 });
    fixture.detectChanges();
    expect(element(fixture).querySelector('.pill')?.textContent).toContain('Live · v1');
    expect(element(fixture).querySelector('.publish-button')?.textContent).toContain('Publish changes');
    expect(element(fixture).querySelector('.turn-off-button')).not.toBeNull();
  });

  it('celebrates the bot going live until the celebration is closed', async () => {
    const fixture = await open(WELCOME_BOT);
    clickPublish(fixture);
    http.expectOne({ method: 'POST', url: PUBLISH_URL }).flush({ version: 1 });
    fixture.detectChanges();
    expect(element(fixture).querySelector('hatch-publish-celebration .title')?.textContent).toContain('Welcome Bot hatched!');
    element(fixture).querySelector<HTMLButtonElement>('hatch-publish-celebration .close-button')!.click();
    fixture.detectChanges();
    expect(element(fixture).querySelector('hatch-publish-celebration')).toBeNull();
  });

  it('does not celebrate a refused publish', async () => {
    const fixture = await open(WELCOME_BOT);
    clickPublish(fixture);
    refusePublish([{ nodeId: 'greeting', message: 'Type the message this step sends.' }]);
    fixture.detectChanges();
    expect(element(fixture).querySelector('hatch-publish-celebration')).toBeNull();
  });

  it('saves a waiting change before publishing, so what is on screen goes live', async () => {
    const fixture = await open(WELCOME_BOT);
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    type(element(fixture).querySelector<HTMLInputElement>('.name-input')!, 'Hello Bot');
    clickPublish(fixture);
    http.expectNone({ method: 'POST', url: PUBLISH_URL });
    const save = http.expectOne({ method: 'PUT', url: FLOW_URL });
    expect((save.request.body as SaveFlowRequest).name).toBe('Hello Bot');
    save.flush(WELCOME_BOT);
    http.expectOne({ method: 'POST', url: PUBLISH_URL });
  });

  it('does not publish when the waiting change could not be saved', async () => {
    const fixture = await open(WELCOME_BOT);
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    type(element(fixture).querySelector<HTMLInputElement>('.name-input')!, '');
    clickPublish(fixture);
    http.expectOne({ method: 'PUT', url: FLOW_URL }).flush({ detail: 'Give your bot a name.' }, { status: 400, statusText: 'Bad Request' });
    fixture.detectChanges();
    http.expectNone({ method: 'POST', url: PUBLISH_URL });
    expect(element(fixture).querySelector<HTMLButtonElement>('.publish-button')?.disabled).toBe(false);
  });

  it('marks the steps a refused publish names and opens the first in the inspector', async () => {
    const fixture = await open(WELCOME_BOT);
    clickPublish(fixture);
    refusePublish([{ nodeId: 'greeting', message: 'Type the message this step sends.' }]);
    fixture.detectChanges();
    expect(card(fixture, 'greeting').classList).toContain('has-problems');
    expect(card(fixture, 'trigger').classList).not.toContain('has-problems');
    expect(element(fixture).querySelector('.problems')?.textContent).toContain('Type the message this step sends.');
    expect(element(fixture).querySelector('.publish-problems')?.textContent).toContain('Fix the steps marked in red');
    expect(element(fixture).querySelector('.pill')?.textContent).toContain('Draft');
  });

  it('shows problems about the whole bot in the banner', async () => {
    const fixture = await open(WELCOME_BOT);
    clickPublish(fixture);
    refusePublish([{ nodeId: null, message: 'Your bot needs a trigger to start from.' }]);
    fixture.detectChanges();
    expect(element(fixture).querySelector('.publish-problems')?.textContent).toContain('Your bot needs a trigger to start from.');
    expect(element(fixture).querySelector('.publish-problems')?.textContent).not.toContain('marked in red');
  });

  it('takes the mark off a step as soon as it changes', async () => {
    const fixture = await open(WELCOME_BOT);
    clickPublish(fixture);
    refusePublish([{ nodeId: 'greeting', message: 'Type the message this step sends.' }]);
    fixture.detectChanges();
    type(element(fixture).querySelector<HTMLTextAreaElement>('.text-area')!, 'Hello!');
    fixture.detectChanges();
    expect(card(fixture, 'greeting').classList).not.toContain('has-problems');
    expect(element(fixture).querySelector('.publish-problems')).toBeNull();
  });

  it('says why publishing failed when the bot itself is fine', async () => {
    const fixture = await open(WELCOME_BOT);
    clickPublish(fixture);
    http.expectOne({ method: 'POST', url: PUBLISH_URL }).flush(null, { status: 502, statusText: 'Bad Gateway' });
    fixture.detectChanges();
    expect(element(fixture).querySelector('.publish-error')?.textContent).toContain("Couldn't reach Hatch just now");
  });

  it('turns a live bot off', async () => {
    const fixture = await open({ ...WELCOME_BOT, liveVersion: 2 });
    expect(element(fixture).querySelector('.pill')?.textContent).toContain('Live · v2');
    element(fixture).querySelector<HTMLButtonElement>('.turn-off-button')!.click();
    fixture.detectChanges();
    http.expectOne({ method: 'POST', url: `${FLOW_URL}/unpublish` }).flush(null, { status: 204, statusText: 'No Content' });
    fixture.detectChanges();
    expect(element(fixture).querySelector('.pill')?.textContent).toContain('Draft');
    expect(element(fixture).querySelector('.turn-off-button')).toBeNull();
    expect(element(fixture).querySelector('.publish-button')?.textContent).toContain('Publish');
  });

  it('says so when the bot is not in this workspace', async () => {
    const fixture = TestBed.createComponent(FlowBuilderPage);
    fixture.componentRef.setInput('id', 'f1');
    TestBed.tick();
    http.expectOne(FLOW_URL).flush({ detail: 'Not here' }, { status: 404, statusText: 'Not Found' });
    await fixture.whenStable();
    expect(element(fixture).querySelector('.missing-heading')?.textContent).toContain("This bot isn't here");
  });
});

async function open(flow: Flow): Promise<ComponentFixture<FlowBuilderPage>> {
  const fixture = TestBed.createComponent(FlowBuilderPage);
  fixture.componentRef.setInput('id', flow.id);
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne(FLOW_URL).flush(flow);
  await fixture.whenStable();
  return fixture;
}

function type(field: HTMLInputElement | HTMLTextAreaElement, text: string): void {
  field.value = text;
  field.dispatchEvent(new Event('input'));
}

function clickPublish(fixture: ComponentFixture<FlowBuilderPage>): void {
  element(fixture).querySelector<HTMLButtonElement>('.publish-button')!.click();
  fixture.detectChanges();
}

function refusePublish(problems: FlowProblem[]): void {
  const refusal: PublishRefusal = { detail: "Your bot isn't ready to go live yet.", problems };
  TestBed.inject(HttpTestingController).expectOne({ method: 'POST', url: PUBLISH_URL }).flush(refusal, { status: 400, statusText: 'Bad Request' });
}

function card(fixture: ComponentFixture<FlowBuilderPage>, nodeId: string): HTMLElement {
  return element(fixture).querySelector<HTMLElement>(`hatch-flow-node-card[data-node-id="${nodeId}"]`)!;
}

function element(fixture: ComponentFixture<FlowBuilderPage>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

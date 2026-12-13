import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Template } from '../templates/templates.models';
import { workspaceInterceptor } from '../workspace/workspace.interceptor';
import { WorkspaceService } from '../workspace/workspace.service';
import { SendTemplateNode } from './flow.models';
import { SendTemplateInspector } from './send-template-inspector';
import { TextInsertion } from './text-insertion';

const HELLO_WORLD: Template = { id: 't1', wabaId: 'waba-bakery', name: 'hello_world', language: 'en_US', category: 'UTILITY', status: 'APPROVED', rejectedReason: null, header: { format: 'TEXT', text: 'Hello World', example: null }, body: 'Welcome!', bodyExamples: [], footer: null, buttons: [], syncedAt: '2026-12-10T10:00:00Z' };
const ORDER_READY: Template = { ...HELLO_WORLD, id: 't2', name: 'order_ready', header: { format: 'TEXT', text: 'Order {{1}}', example: '#1042' }, body: 'Hi {{1}}, your order {{2}} is ready', bodyExamples: ['Robin', '#1042'] };
const COLLECT: Template = { ...ORDER_READY, id: 't5', buttons: [{ type: 'QUICK_REPLY', text: 'On my way', url: null, phoneNumber: null }, { type: 'URL', text: 'Track it', url: 'https://bakery.example/track', phoneNumber: null }, { type: 'QUICK_REPLY', text: 'Need more time', url: null, phoneNumber: null }] };
const PAUSED: Template = { ...HELLO_WORLD, id: 't3', name: 'spring_menu', status: 'PAUSED' };
const WITH_IMAGE: Template = { ...HELLO_WORLD, id: 't4', name: 'weekend_offer', header: { format: 'IMAGE', text: null, example: null } };
const NOTHING_PICKED: SendTemplateNode = { id: 's1', type: 'sendTemplate', position: { x: 0, y: 0 }, templateName: '', language: '', header: null, body: '', headerValues: [], bodyValues: [], waitForTap: false, quickReplies: [], variable: '' };

describe('SendTemplateInspector', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [SendTemplateInspector], providers: [TextInsertion, provideHttpClient(withInterceptors([workspaceInterceptor])), provideHttpClientTesting()] });
    TestBed.inject(WorkspaceService).select('workspace-1');
  });

  it('offers only approved templates without media at the top', async () => {
    const { fixture } = await inspect(NOTHING_PICKED, [HELLO_WORLD, ORDER_READY, PAUSED, WITH_IMAGE]);
    const options = Array.from(element(fixture).querySelectorAll<HTMLOptionElement>('option:not([disabled])'), (option) => option.textContent?.trim());
    expect(options).toEqual(['hello_world · en_US', 'order_ready · en_US']);
  });

  it('keeps a copy of the picked template’s text, with a blank value per variable', async () => {
    const { fixture, changes } = await inspect(NOTHING_PICKED, [ORDER_READY]);
    const picker = element(fixture).querySelector<HTMLSelectElement>('select')!;
    picker.value = 't2';
    picker.dispatchEvent(new Event('change'));
    expect(changes.at(-1)).toEqual({ ...NOTHING_PICKED, templateName: 'order_ready', language: 'en_US', header: 'Order {{1}}', body: 'Hi {{1}}, your order {{2}} is ready', headerValues: [''], bodyValues: ['', ''], quickReplies: [], waitForTap: false, variable: '' });
  });

  it('asks for each blank with the template’s example, and fills it in', async () => {
    const picked: SendTemplateNode = { ...NOTHING_PICKED, templateName: 'order_ready', language: 'en_US', header: 'Order {{1}}', body: 'Hi {{1}}, your order {{2}} is ready', headerValues: [''], bodyValues: ['{{contact.name}}', ''] };
    const { fixture, changes } = await inspect(picked, [ORDER_READY]);
    const fields = [...element(fixture).querySelectorAll<HTMLTextAreaElement>('textarea')];
    expect(fields.map((field) => field.placeholder)).toEqual(['e.g. #1042', 'e.g. Robin', 'e.g. #1042']);
    fields[2].value = '{{vars.order}}';
    fields[2].dispatchEvent(new Event('input'));
    expect(changes.at(-1)?.bodyValues).toEqual(['{{contact.name}}', '{{vars.order}}']);
    expect(changes.at(-1)?.headerValues).toEqual(['']);
  });

  it('keeps a copy of the picked template’s quick replies, without its other buttons', async () => {
    const { fixture, changes } = await inspect(NOTHING_PICKED, [COLLECT]);
    const picker = element(fixture).querySelector<HTMLSelectElement>('select')!;
    picker.value = 't5';
    picker.dispatchEvent(new Event('change'));
    expect(changes.at(-1)?.quickReplies).toEqual(['On my way', 'Need more time']);
    expect(changes.at(-1)?.waitForTap).toBe(false);
  });

  it('doesn’t offer to wait for a tap on a template without quick replies', async () => {
    const { fixture } = await inspect({ ...NOTHING_PICKED, templateName: 'order_ready', language: 'en_US', body: 'Hi' }, [ORDER_READY]);
    expect(element(fixture).querySelector('input[type="checkbox"]')).toBeNull();
  });

  it('waits for a tap once it’s turned on', async () => {
    const { fixture, changes } = await inspect({ ...NOTHING_PICKED, templateName: 'order_ready', language: 'en_US', body: 'Hi', quickReplies: ['On my way'] }, [COLLECT]);
    element(fixture).querySelector<HTMLInputElement>('input[type="checkbox"]')!.click();
    expect(changes.at(-1)?.waitForTap).toBe(true);
  });

  it('forgets the tapped reply’s name when it stops waiting', async () => {
    const waiting: SendTemplateNode = { ...NOTHING_PICKED, templateName: 'order_ready', language: 'en_US', body: 'Hi', quickReplies: ['On my way'], waitForTap: true, variable: 'reply' };
    const { fixture, changes } = await inspect(waiting, [COLLECT]);
    expect(element(fixture).querySelector('#template-variable')).not.toBeNull();
    element(fixture).querySelector<HTMLInputElement>('input[type="checkbox"]')!.click();
    expect(changes.at(-1)).toEqual({ ...waiting, waitForTap: false, variable: '' });
  });

  it('says so when the picked template isn’t approved any more', async () => {
    const paused: SendTemplateNode = { ...NOTHING_PICKED, templateName: 'spring_menu', language: 'en_US', body: 'Welcome!' };
    const { fixture } = await inspect(paused, [PAUSED]);
    expect(element(fixture).querySelector('.field-warning')?.textContent).toContain('spring_menu (en_US) isn’t approved any more');
  });
});

async function inspect(node: SendTemplateNode, templates: Template[]): Promise<{ fixture: ComponentFixture<SendTemplateInspector>; changes: SendTemplateNode[] }> {
  const fixture = TestBed.createComponent(SendTemplateInspector);
  fixture.componentRef.setInput('node', node);
  const changes: SendTemplateNode[] = [];
  fixture.componentInstance.changed.subscribe((changed) => changes.push(changed));
  TestBed.tick();
  TestBed.inject(HttpTestingController).expectOne('/api/templates').flush(templates);
  await fixture.whenStable();
  return { fixture, changes };
}

function element(fixture: ComponentFixture<SendTemplateInspector>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

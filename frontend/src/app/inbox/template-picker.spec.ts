import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Template } from '../templates/templates.models';
import { TemplateMessage } from './inbox.models';
import { TemplatePicker } from './template-picker';

const HELLO_WORLD: Template = { id: 't1', wabaId: 'waba-bakery', name: 'hello_world', language: 'en_US', category: 'UTILITY', status: 'APPROVED', rejectedReason: null, header: null, body: 'Welcome!', bodyExamples: [], footer: null, buttons: [], syncedAt: '2026-12-10T10:00:00Z' };
const ORDER_READY: Template = { ...HELLO_WORLD, id: 't2', name: 'order_ready', header: { format: 'TEXT', text: 'Order {{1}}', example: '#1042' }, body: 'Hi {{1}}, your order {{2}} is ready', bodyExamples: ['Robin', '#1042'] };
const IN_REVIEW: Template = { ...HELLO_WORLD, id: 't3', name: 'spring_menu', status: 'PENDING' };
const WITH_IMAGE: Template = { ...HELLO_WORLD, id: 't5', name: 'weekend_offer', header: { format: 'IMAGE', text: null, example: null } };

describe('TemplatePicker', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [TemplatePicker] });
  });

  it('offers only approved templates', async () => {
    const { fixture } = await openWith([HELLO_WORLD, IN_REVIEW, WITH_IMAGE]);
    expect(choiceNames(fixture)).toEqual(['hello_world', 'weekend_offer']);
  });

  it('can’t pick a template with an image at the top yet', async () => {
    const { fixture } = await openWith([WITH_IMAGE]);
    const choice = element(fixture).querySelector<HTMLButtonElement>('.choice');
    expect(choice?.disabled).toBe(true);
    expect(choice?.textContent).toContain('Needs a file, coming later');
  });

  it('says so when there’s nothing to send', async () => {
    const { fixture } = await openWith([IN_REVIEW]);
    expect(element(fixture).querySelector('.picker-empty')?.textContent).toContain('no approved templates');
  });

  it('sends a template without variables straight from its preview', async () => {
    const { fixture, sent } = await openWith([HELLO_WORLD]);
    await pick(fixture, 0);
    expect(element(fixture).querySelector('hatch-template-preview .body')?.textContent).toBe('Welcome!');
    await submit(fixture);
    expect(sent).toEqual([{ name: 'hello_world', language: 'en_US', headerValues: [], bodyValues: [], text: 'Welcome!' }]);
  });

  it('asks for each variable, shows it in the preview, and sends the filled-in text', async () => {
    const { fixture, sent } = await openWith([ORDER_READY]);
    await pick(fixture, 0);
    const fields = [...element(fixture).querySelectorAll<HTMLInputElement>('.field-input')];
    expect(fields.map((field) => field.placeholder)).toEqual(['e.g. #1042', 'e.g. Robin', 'e.g. #1042']);
    await type(fixture, fields[0], '#2001');
    await type(fixture, fields[1], ' Sam ');
    await type(fixture, fields[2], '#2001');
    expect(element(fixture).querySelector('hatch-template-preview .body')?.textContent).toBe('Hi  Sam , your order #2001 is ready');
    await submit(fixture);
    expect(sent).toEqual([{ name: 'order_ready', language: 'en_US', headerValues: ['#2001'], bodyValues: ['Sam', '#2001'], text: 'Hi Sam, your order #2001 is ready' }]);
  });

  it('won’t send until every variable is filled in', async () => {
    const { fixture, sent } = await openWith([ORDER_READY]);
    await pick(fixture, 0);
    await type(fixture, element(fixture).querySelector<HTMLInputElement>('.field-input')!, '#2001');
    expect(element(fixture).querySelector<HTMLButtonElement>('.fill-send')?.disabled).toBe(true);
    await submit(fixture);
    expect(sent).toEqual([]);
  });
});

async function openWith(templates: Template[]): Promise<{ fixture: ComponentFixture<TemplatePicker>; sent: TemplateMessage[] }> {
  const fixture = TestBed.createComponent(TemplatePicker);
  fixture.componentRef.setInput('templates', templates);
  const sent: TemplateMessage[] = [];
  fixture.componentInstance.send.subscribe((message) => sent.push(message));
  await fixture.whenStable();
  return { fixture, sent };
}

async function pick(fixture: ComponentFixture<TemplatePicker>, index: number): Promise<void> {
  element(fixture).querySelectorAll<HTMLButtonElement>('.choice')[index].click();
  await fixture.whenStable();
}

async function type(fixture: ComponentFixture<TemplatePicker>, field: HTMLInputElement, value: string): Promise<void> {
  field.value = value;
  field.dispatchEvent(new Event('input'));
  await fixture.whenStable();
}

async function submit(fixture: ComponentFixture<TemplatePicker>): Promise<void> {
  element(fixture).querySelector('form')?.dispatchEvent(new SubmitEvent('submit'));
  await fixture.whenStable();
}

function choiceNames(fixture: ComponentFixture<TemplatePicker>): string[] {
  return Array.from(element(fixture).querySelectorAll('.choice-name'), (name) => name.textContent ?? '');
}

function element(fixture: ComponentFixture<TemplatePicker>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

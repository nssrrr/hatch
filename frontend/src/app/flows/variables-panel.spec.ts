import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FlowVariable } from './flow-variables';
import { AskQuestionNode, ParseNode, SetVariableNode, WebhookNode } from './flow.models';
import { TextInsertion } from './text-insertion';
import { VariablesPanel } from './variables-panel';

const GUESTS: AskQuestionNode = { id: 'q1', type: 'askQuestion', position: { x: 0, y: 0 }, text: 'How many of you?', variable: 'guests' };
const MORE_GUESTS: SetVariableNode = { id: 's1', type: 'setVariable', position: { x: 0, y: 0 }, variable: 'guests', value: '4' };
const NUMBER: ParseNode = { id: 'p1', type: 'parse', position: { x: 0, y: 0 }, source: 'guests', kind: 'NUMBER', variable: 'guests' };
const LONG: AskQuestionNode = { id: 'q2', type: 'askQuestion', position: { x: 0, y: 0 }, text: 'Which day would you like to come in for your table?', variable: 'day' };
const LOOKUP: WebhookNode = { id: 'w1', type: 'webhook', position: { x: 0, y: 0 }, url: 'https://example.com', saves: [{ path: 'order.status', variable: 'status' }] };
const UNWRITTEN: AskQuestionNode = { id: 'q3', type: 'askQuestion', position: { x: 0, y: 0 }, text: ' ', variable: 'name' };

describe('VariablesPanel', () => {
  beforeEach(() => TestBed.configureTestingModule({ imports: [VariablesPanel], providers: [TextInsertion] }));

  it('lists the customer’s details, then each kept value with the steps that set it', async () => {
    const fixture = await show([{ name: 'guests', setBy: [GUESTS, MORE_GUESTS] }]);
    expect(names(fixture)).toEqual(["Customer's name", "Customer's number", 'guests']);
    expect(sources(fixture)[2]).toBe('Set by How many of you?, Set variable');
  });

  it('names a Parse that keeps what it finds under the same name', async () => {
    const fixture = await show([{ name: 'guests', setBy: [GUESTS, NUMBER] }]);
    expect(sources(fixture)[2]).toBe('Set by How many of you?, Parse');
  });

  it('names a Webhook that saves a value from its answer', async () => {
    const fixture = await show([{ name: 'status', setBy: [LOOKUP] }]);
    expect(sources(fixture)[2]).toBe('Set by Webhook');
  });

  it('cuts a long question short and names a question with no text yet by its kind', async () => {
    const fixture = await show([{ name: 'day', setBy: [LONG] }, { name: 'name', setBy: [UNWRITTEN] }]);
    expect(sources(fixture).slice(2)).toEqual(['Set by Which day would you like to…', 'Set by Ask question']);
  });

  it('greys the buttons out until a text box is on screen to take them', async () => {
    const fixture = await show([{ name: 'guests', setBy: [GUESTS] }]);
    expect(buttons(fixture).every((button) => button.disabled)).toBe(true);
    expect(text(fixture, '.panel-hint')).toContain('Pick a message or a question');
  });

  it('puts the clicked value in the text box on screen, without taking its focus', async () => {
    const fixture = await show([{ name: 'guests', setBy: [GUESTS] }]);
    const inserted: string[] = [];
    TestBed.inject(TextInsertion).register((token) => inserted.push(token));
    await fixture.whenStable();
    const press = new MouseEvent('mousedown', { bubbles: true, cancelable: true });
    buttons(fixture)[2].dispatchEvent(press);
    buttons(fixture)[2].click();
    expect(press.defaultPrevented).toBe(true);
    expect(inserted).toEqual(['{{vars.guests}}']);
    expect(text(fixture, '.panel-hint')).toContain('where the cursor is');
  });

  it('says how to keep a value when the bot keeps none yet', async () => {
    const fixture = await show([]);
    expect(names(fixture)).toEqual(["Customer's name", "Customer's number"]);
    expect(text(fixture, '.empty')).toContain('Add a step that keeps one');
  });
});

async function show(variables: FlowVariable[]): Promise<ComponentFixture<VariablesPanel>> {
  const fixture = TestBed.createComponent(VariablesPanel);
  fixture.componentRef.setInput('variables', variables);
  await fixture.whenStable();
  return fixture;
}

function buttons(fixture: ComponentFixture<VariablesPanel>): HTMLButtonElement[] {
  return [...(fixture.nativeElement as HTMLElement).querySelectorAll<HTMLButtonElement>('.item')];
}

function names(fixture: ComponentFixture<VariablesPanel>): string[] {
  return buttons(fixture).map((button) => button.querySelector('.item-name')!.textContent!.trim());
}

function sources(fixture: ComponentFixture<VariablesPanel>): string[] {
  return buttons(fixture).map((button) => button.querySelector('.item-source')!.textContent!.trim());
}

function text(fixture: ComponentFixture<VariablesPanel>, selector: string): string {
  return (fixture.nativeElement as HTMLElement).querySelector(selector)?.textContent ?? '';
}

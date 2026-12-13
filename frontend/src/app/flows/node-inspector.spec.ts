import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AskQuestionNode, ConditionNode, DelayNode, FlowNode, ParseNode, SendMessageNode, SetVariableNode, WebhookNode } from './flow.models';
import { NodeInspector } from './node-inspector';
import { TextInsertion } from './text-insertion';

const GREETING: SendMessageNode = { id: 'greeting', type: 'sendMessage', position: { x: 0, y: 0 }, text: 'Hi !' };
const CHECK: ConditionNode = { id: 'check', type: 'condition', position: { x: 0, y: 0 }, variable: '', operator: 'IS', value: '' };
const PLAN: SetVariableNode = { id: 'plan', type: 'setVariable', position: { x: 0, y: 0 }, variable: 'plan', value: '' };
const COUNT: ParseNode = { id: 'count', type: 'parse', position: { x: 0, y: 0 }, source: '', kind: 'NUMBER', variable: '' };
const REMIND: DelayNode = { id: 'remind', type: 'delay', position: { x: 0, y: 0 }, amount: 5, unit: 'MINUTES' };
const ORDER: WebhookNode = { id: 'order', type: 'webhook', position: { x: 0, y: 0 }, url: '', saves: [] };
const GUESTS: AskQuestionNode = { id: 'guests', type: 'askQuestion', position: { x: 0, y: 0 }, text: 'How many of you?', variable: 'guests' };

describe('NodeInspector', () => {
  beforeEach(() => TestBed.configureTestingModule({ imports: [NodeInspector], providers: [TextInsertion] }));

  it('puts the customer’s name in the message at once, with the cursor after it, so typing carries on', async () => {
    const { fixture, changes } = await inspect(GREETING);
    const message = textArea(fixture);
    message.focus();
    message.setSelectionRange(3, 3);
    insertButton(fixture).click();
    expect(message.value).toBe('Hi {{contact.name}}!');
    expect(message.selectionStart).toBe(19);
    expect(changes.at(-1)).toEqual(expect.objectContaining({ text: 'Hi {{contact.name}}!' }));
  });

  it('leaves the focus in the message when an insert button is pressed', async () => {
    const { fixture } = await inspect(GREETING);
    const press = new MouseEvent('mousedown', { bubbles: true, cancelable: true });
    insertButton(fixture).dispatchEvent(press);
    expect(press.defaultPrevented).toBe(true);
  });

  it('puts a kept answer in the message', async () => {
    const { fixture, changes } = await inspect(GREETING, ['guests']);
    const message = textArea(fixture);
    message.setSelectionRange(3, 3);
    tokenButton(fixture, '{{vars.guests}}').click();
    expect(changes.at(-1)).toEqual(expect.objectContaining({ text: 'Hi {{vars.guests}}!' }));
  });

  it('offers a button per kept answer, after the customer’s details', async () => {
    const { fixture } = await inspect(GREETING, ['guests', 'name']);
    const labels = [...(fixture.nativeElement as HTMLElement).querySelectorAll('.insertable')].map((button) => button.textContent?.trim());
    expect(labels).toEqual(["+ Customer's name", "+ Customer's number", '+ guests', '+ name']);
  });

  it('edits a question’s text with the same insert buttons', async () => {
    const { fixture, changes } = await inspect(GUESTS, ['name']);
    const question = textArea(fixture);
    question.setSelectionRange(0, 0);
    tokenButton(fixture, '{{vars.name}}').click();
    expect(changes.at(-1)).toEqual({ ...GUESTS, text: '{{vars.name}}How many of you?' });
  });

  it('names the answer a question keeps', async () => {
    const { fixture, changes } = await inspect(GUESTS);
    typeInto(answerName(fixture), 'people');
    expect(changes.at(-1)).toEqual({ ...GUESTS, variable: 'people' });
  });

  it('says how to fix an answer’s name as soon as it’s typed', async () => {
    const { fixture } = await inspect({ ...GUESTS, variable: 'how many' });
    expect(answerName(fixture).getAttribute('aria-invalid')).toBe('true');
    expect((fixture.nativeElement as HTMLElement).querySelector('.field-error')?.textContent).toContain('letters, digits and _');
  });

  it('picks the answer a condition checks from the answers the flow keeps', async () => {
    const { fixture, changes } = await inspect(CHECK, ['choice', 'guests']);
    choose(select(fixture, '#condition-answer'), 'guests');
    expect(changes.at(-1)).toEqual({ ...CHECK, variable: 'guests' });
  });

  it('changes how a condition compares, and what with', async () => {
    const { fixture, changes } = await inspect({ ...CHECK, variable: 'guests' }, ['guests']);
    choose(select(fixture, '#condition-operator'), 'GREATER_THAN');
    expect(changes.at(-1)).toEqual(expect.objectContaining({ operator: 'GREATER_THAN' }));
    fixture.componentRef.setInput('node', { ...CHECK, variable: 'guests', operator: 'GREATER_THAN' });
    await fixture.whenStable();
    typeInto(valueField(fixture)!, '8');
    expect(changes.at(-1)).toEqual({ ...CHECK, variable: 'guests', operator: 'GREATER_THAN', value: '8' });
  });

  it('asks for nothing to compare with when the condition checks for an empty answer', async () => {
    const { fixture } = await inspect({ ...CHECK, variable: 'guests', operator: 'IS_EMPTY' }, ['guests']);
    expect(valueField(fixture)).toBeNull();
  });

  it('keeps a condition’s answer on the list after the question keeping it is gone', async () => {
    const { fixture } = await inspect({ ...CHECK, variable: 'gone' }, ['guests']);
    const answer = select(fixture, '#condition-answer');
    expect(answer.value).toBe('gone');
    expect([...answer.options].map((option) => option.value)).toEqual(['', 'guests', 'gone']);
  });

  it('says to add a question first when the flow keeps no answers', async () => {
    const { fixture } = await inspect(CHECK);
    expect((fixture.nativeElement as HTMLElement).querySelector('.empty-field')?.textContent).toContain('add one that keeps an answer');
  });

  it('names the value a Set variable keeps', async () => {
    const { fixture, changes } = await inspect(PLAN);
    typeInto(valueName(fixture), 'tier');
    expect(changes.at(-1)).toEqual({ ...PLAN, variable: 'tier' });
  });

  it('says how to fix a value’s name as soon as it’s typed', async () => {
    const { fixture } = await inspect({ ...PLAN, variable: 'my plan' });
    expect(valueName(fixture).getAttribute('aria-invalid')).toBe('true');
    expect((fixture.nativeElement as HTMLElement).querySelector('.field-error')?.textContent).toContain('Use letters, digits and _');
  });

  it('puts the customer’s details and kept answers in a Set variable’s value', async () => {
    const { fixture, changes } = await inspect(PLAN, ['guests']);
    tokenButton(fixture, '{{vars.guests}}').click();
    expect(changes.at(-1)).toEqual({ ...PLAN, value: '{{vars.guests}}' });
    expect(tokenButton(fixture, '{{contact.name}}')).toBeTruthy();
  });

  it('holds a Set variable’s value to what the bot keeps', async () => {
    const { fixture } = await inspect(PLAN);
    expect(textArea(fixture).getAttribute('maxlength')).toBe('1000');
    expect((fixture.nativeElement as HTMLElement).querySelector('.count')?.textContent).toContain('/ 1000');
  });

  it('takes a value from the variables panel where the cursor was, even after the text lost the focus', async () => {
    const { fixture, changes } = await inspect(GREETING);
    const message = textArea(fixture);
    message.focus();
    message.setSelectionRange(3, 3);
    message.blur();
    TestBed.inject(TextInsertion).insert('{{vars.guests}}');
    expect(message.value).toBe('Hi {{vars.guests}}!');
    expect(changes.at(-1)).toEqual(expect.objectContaining({ text: 'Hi {{vars.guests}}!' }));
  });

  it('lets the variables panel go when the step on screen has no text', async () => {
    const { fixture } = await inspect(GREETING);
    expect(TestBed.inject(TextInsertion).canInsert()).toBe(true);
    fixture.componentRef.setInput('node', CHECK);
    await fixture.whenStable();
    expect(TestBed.inject(TextInsertion).canInsert()).toBe(false);
  });

  it('sets how long a Delay waits, in minutes or hours', async () => {
    const { fixture, changes } = await inspect(REMIND);
    typeInto((fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('#delay-amount')!, '2');
    expect(changes.at(-1)).toEqual({ ...REMIND, amount: 2 });
    choose(select(fixture, '#delay-unit'), 'HOURS');
    expect(changes.at(-1)).toEqual({ ...REMIND, unit: 'HOURS' });
  });

  it('counts an emptied Delay as 0, for publishing to refuse', async () => {
    const { fixture, changes } = await inspect(REMIND);
    typeInto((fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('#delay-amount')!, '');
    expect(changes.at(-1)).toEqual({ ...REMIND, amount: 0 });
  });

  it('sets the address a Webhook calls', async () => {
    const { fixture, changes } = await inspect(ORDER);
    typeInto((fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('#webhook-url')!, 'https://example.com/orders');
    expect(changes.at(-1)).toEqual({ ...ORDER, url: 'https://example.com/orders' });
  });

  it('adds a value to save from a Webhook\'s answer, with its place and its name', async () => {
    const { fixture, changes } = await inspect(ORDER);
    button(fixture, '+ Save a value').click();
    expect(changes.at(-1)).toEqual({ ...ORDER, saves: [{ path: '', variable: '' }] });
    fixture.componentRef.setInput('node', changes.at(-1));
    await fixture.whenStable();
    const element = fixture.nativeElement as HTMLElement;
    typeInto(element.querySelector<HTMLInputElement>('[aria-label="Where value 1 is in the answer"]')!, 'order.status');
    expect(changes.at(-1)).toEqual({ ...ORDER, saves: [{ path: 'order.status', variable: '' }] });
    typeInto(element.querySelector<HTMLInputElement>('[aria-label="Name for value 1"]')!, 'status');
    expect(changes.at(-1)).toEqual({ ...ORDER, saves: [{ path: '', variable: 'status' }] });
  });

  it('stops saving a value from a Webhook\'s answer', async () => {
    const saving: WebhookNode = { ...ORDER, saves: [{ path: 'order.status', variable: 'status' }] };
    const { fixture, changes } = await inspect(saving);
    button(fixture, 'Stop saving status').click();
    expect(changes.at(-1)).toEqual({ ...ORDER, saves: [] });
  });

  it('picks the answer a Parse reads and names what it finds', async () => {
    const { fixture, changes } = await inspect(COUNT, ['guests']);
    choose(select(fixture, '#parse-source'), 'guests');
    expect(changes.at(-1)).toEqual({ ...COUNT, source: 'guests' });
    typeInto(parseName(fixture), 'guests');
    expect(changes.at(-1)).toEqual({ ...COUNT, variable: 'guests' });
  });

  it('lists the rules for what a Parse looks for', async () => {
    const { fixture, changes } = await inspect(COUNT, ['guests']);
    expect(rules(fixture)[0]).toContain('first number');
    choose(select(fixture, '#parse-kind'), 'YES_NO');
    expect(changes.at(-1)).toEqual({ ...COUNT, kind: 'YES_NO' });
    fixture.componentRef.setInput('node', { ...COUNT, kind: 'YES_NO' });
    await fixture.whenStable();
    expect(rules(fixture).join(' ')).toContain('so "not sure" isn\'t found');
  });

  it('flags a wrong name for what a Parse finds as it’s typed', async () => {
    const { fixture } = await inspect({ ...COUNT, variable: '4guests' });
    expect(parseName(fixture).getAttribute('aria-invalid')).toBe('true');
  });

  it('says what to fix on this step before it can be published', async () => {
    const { fixture } = await inspect(GREETING);
    fixture.componentRef.setInput('problems', ['This step never runs: connect it or delete it.']);
    await fixture.whenStable();
    expect((fixture.nativeElement as HTMLElement).querySelector('.problems')?.textContent).toContain('This step never runs');
  });

  it('shows no problems box when the step is fine', async () => {
    const { fixture } = await inspect(GREETING);
    expect((fixture.nativeElement as HTMLElement).querySelector('.problems')).toBeNull();
  });
});

async function inspect(node: FlowNode, variables: string[] = []): Promise<{ fixture: ComponentFixture<NodeInspector>; changes: FlowNode[] }> {
  const fixture = TestBed.createComponent(NodeInspector);
  fixture.componentRef.setInput('node', node);
  fixture.componentRef.setInput('variables', variables);
  const changes: FlowNode[] = [];
  fixture.componentInstance.changed.subscribe((changed) => changes.push(changed));
  await fixture.whenStable();
  return { fixture, changes };
}

// By its text, or by its label when it only shows a sign
function button(fixture: ComponentFixture<NodeInspector>, name: string): HTMLButtonElement {
  const buttons = [...(fixture.nativeElement as HTMLElement).querySelectorAll<HTMLButtonElement>('button')];
  return buttons.find((candidate) => candidate.textContent?.trim() === name || candidate.getAttribute('aria-label') === name)!;
}

function textArea(fixture: ComponentFixture<NodeInspector>): HTMLTextAreaElement {
  return (fixture.nativeElement as HTMLElement).querySelector<HTMLTextAreaElement>('textarea')!;
}

function insertButton(fixture: ComponentFixture<NodeInspector>): HTMLButtonElement {
  return (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>('.insertable')!;
}

function tokenButton(fixture: ComponentFixture<NodeInspector>, token: string): HTMLButtonElement {
  return (fixture.nativeElement as HTMLElement).querySelector<HTMLButtonElement>(`.insertable[data-token="${token}"]`)!;
}

function answerName(fixture: ComponentFixture<NodeInspector>): HTMLInputElement {
  return (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('#answer-name')!;
}

function typeInto(field: HTMLInputElement, text: string): void {
  field.value = text;
  field.dispatchEvent(new Event('input'));
}

function select(fixture: ComponentFixture<NodeInspector>, selector: string): HTMLSelectElement {
  return (fixture.nativeElement as HTMLElement).querySelector<HTMLSelectElement>(selector)!;
}

function choose(field: HTMLSelectElement, value: string): void {
  field.value = value;
  field.dispatchEvent(new Event('change'));
}

function valueField(fixture: ComponentFixture<NodeInspector>): HTMLInputElement | null {
  return (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('#condition-value');
}

function valueName(fixture: ComponentFixture<NodeInspector>): HTMLInputElement {
  return (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('#value-name')!;
}

function parseName(fixture: ComponentFixture<NodeInspector>): HTMLInputElement {
  return (fixture.nativeElement as HTMLElement).querySelector<HTMLInputElement>('#parse-name')!;
}

function rules(fixture: ComponentFixture<NodeInspector>): string[] {
  return [...(fixture.nativeElement as HTMLElement).querySelectorAll('.rules li')].map((rule) => rule.textContent ?? '');
}

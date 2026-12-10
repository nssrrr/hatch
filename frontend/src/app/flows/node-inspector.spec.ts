import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AskQuestionNode, ConditionNode, FlowNode, SendMessageNode, SetVariableNode } from './flow.models';
import { NodeInspector } from './node-inspector';
import { TextInsertion } from './text-insertion';

const GREETING: SendMessageNode = { id: 'greeting', type: 'sendMessage', position: { x: 0, y: 0 }, text: 'Hi !' };
const CHECK: ConditionNode = { id: 'check', type: 'condition', position: { x: 0, y: 0 }, variable: '', operator: 'IS', value: '' };
const PLAN: SetVariableNode = { id: 'plan', type: 'setVariable', position: { x: 0, y: 0 }, variable: 'plan', value: '' };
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
    expect((fixture.nativeElement as HTMLElement).querySelector('.empty-field')?.textContent).toContain('Add an Ask question');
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

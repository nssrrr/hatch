import { ComponentFixture, TestBed } from '@angular/core/testing';
import { FlowNode, SendMessageNode } from './flow.models';
import { NodeInspector } from './node-inspector';

const GREETING: SendMessageNode = { id: 'greeting', type: 'sendMessage', position: { x: 0, y: 0 }, text: 'Hi !' };

describe('NodeInspector', () => {
  beforeEach(() => TestBed.configureTestingModule({ imports: [NodeInspector] }));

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

async function inspect(node: FlowNode): Promise<{ fixture: ComponentFixture<NodeInspector>; changes: FlowNode[] }> {
  const fixture = TestBed.createComponent(NodeInspector);
  fixture.componentRef.setInput('node', node);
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

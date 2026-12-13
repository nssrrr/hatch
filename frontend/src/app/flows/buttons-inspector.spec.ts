import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ButtonsInspector } from './buttons-inspector';
import { ButtonsNode } from './flow.models';
import { TextInsertion } from './text-insertion';

const PICK_UP_OR_DELIVERY: ButtonsNode = { id: 'b1', type: 'buttons', position: { x: 0, y: 0 }, text: 'Pick up or delivery?', choices: [{ id: 'pickup', title: 'Pick up' }, { id: 'delivery', title: 'Delivery' }], variable: '' };

describe('ButtonsInspector', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [ButtonsInspector], providers: [TextInsertion] });
  });

  it('renames a button as you type, keeping its ID', async () => {
    const { fixture, changes } = await inspect(PICK_UP_OR_DELIVERY);
    const second = titleBoxes(fixture)[1];
    second.value = 'Bring it to me';
    second.dispatchEvent(new Event('input'));
    expect(changes.at(-1)?.choices).toEqual([{ id: 'pickup', title: 'Pick up' }, { id: 'delivery', title: 'Bring it to me' }]);
  });

  it('adds a button with a new ID', async () => {
    const { fixture, changes } = await inspect(PICK_UP_OR_DELIVERY);
    addButton(fixture)!.click();
    expect(changes.at(-1)?.choices).toEqual([...PICK_UP_OR_DELIVERY.choices, { id: expect.stringMatching(/^c[a-z0-9]{6}$/), title: '' }]);
  });

  it('offers no Add once there are three buttons', async () => {
    const { fixture } = await inspect({ ...PICK_UP_OR_DELIVERY, choices: [...PICK_UP_OR_DELIVERY.choices, { id: 'later', title: 'Later' }] });
    expect(addButton(fixture)).toBeNull();
  });

  it('removes a button', async () => {
    const { fixture, changes } = await inspect(PICK_UP_OR_DELIVERY);
    element(fixture).querySelector<HTMLButtonElement>('[aria-label="Remove Pick up"]')!.click();
    expect(changes.at(-1)?.choices).toEqual([{ id: 'delivery', title: 'Delivery' }]);
  });

  it('offers no Remove on the last button', async () => {
    const { fixture } = await inspect({ ...PICK_UP_OR_DELIVERY, choices: [{ id: 'pickup', title: 'Pick up' }] });
    expect(element(fixture).querySelector('.choice-remove')).toBeNull();
  });

  it('stops a title at WhatsApp’s 20 characters', async () => {
    const { fixture } = await inspect(PICK_UP_OR_DELIVERY);
    expect(titleBoxes(fixture)[0].maxLength).toBe(20);
  });
});

async function inspect(node: ButtonsNode): Promise<{ fixture: ComponentFixture<ButtonsInspector>; changes: ButtonsNode[] }> {
  const fixture = TestBed.createComponent(ButtonsInspector);
  fixture.componentRef.setInput('node', node);
  const changes: ButtonsNode[] = [];
  fixture.componentInstance.changed.subscribe((changed) => changes.push(changed));
  await fixture.whenStable();
  return { fixture, changes };
}

function element(fixture: ComponentFixture<ButtonsInspector>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

function titleBoxes(fixture: ComponentFixture<ButtonsInspector>): HTMLInputElement[] {
  return [...element(fixture).querySelectorAll<HTMLInputElement>('.choice .text-input')];
}

function addButton(fixture: ComponentFixture<ButtonsInspector>): HTMLButtonElement | null {
  return element(fixture).querySelector<HTMLButtonElement>('.add-choice');
}

import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ListNode } from './flow.models';
import { ListInspector } from './list-inspector';
import { TextInsertion } from './text-insertion';

const BREADS: ListNode = { id: 'l1', type: 'list', position: { x: 0, y: 0 }, text: 'Which bread?', buttonLabel: 'See the breads', choices: [{ id: 'sourdough', title: 'Sourdough', description: '' }, { id: 'rye', title: 'Rye', description: '' }], variable: '' };

describe('ListInspector', () => {
  beforeEach(() => {
    TestBed.configureTestingModule({ imports: [ListInspector], providers: [TextInsertion] });
  });

  it('renames the button that opens the list', async () => {
    const { fixture, changes } = await inspect(BREADS);
    const label = element(fixture).querySelector<HTMLInputElement>('#list-button')!;
    label.value = 'Our breads';
    label.dispatchEvent(new Event('input'));
    expect(changes.at(-1)?.buttonLabel).toBe('Our breads');
  });

  it('gives a choice a description, keeping its title and ID', async () => {
    const { fixture, changes } = await inspect(BREADS);
    const description = element(fixture).querySelector<HTMLInputElement>('[aria-label="Description of choice 1"]')!;
    description.value = 'Our house loaf';
    description.dispatchEvent(new Event('input'));
    expect(changes.at(-1)?.choices[0]).toEqual({ id: 'sourdough', title: 'Sourdough', description: 'Our house loaf' });
  });

  it('adds a choice with a new ID', async () => {
    const { fixture, changes } = await inspect(BREADS);
    addChoice(fixture)!.click();
    expect(changes.at(-1)?.choices.at(-1)).toEqual({ id: expect.stringMatching(/^c[a-z0-9]{6}$/), title: '', description: '' });
  });

  it('offers no Add once there are ten choices', async () => {
    const ten = Array.from({ length: 10 }, (_, n) => ({ id: 'c' + n, title: 'Bread ' + n, description: '' }));
    const { fixture } = await inspect({ ...BREADS, choices: ten });
    expect(addChoice(fixture)).toBeNull();
  });

  it('stops a title at WhatsApp’s 24 characters and a description at 72', async () => {
    const { fixture } = await inspect(BREADS);
    expect(element(fixture).querySelector<HTMLInputElement>('[aria-label="Choice 1"]')!.maxLength).toBe(24);
    expect(element(fixture).querySelector<HTMLInputElement>('[aria-label="Description of choice 1"]')!.maxLength).toBe(72);
  });
});

async function inspect(node: ListNode): Promise<{ fixture: ComponentFixture<ListInspector>; changes: ListNode[] }> {
  const fixture = TestBed.createComponent(ListInspector);
  fixture.componentRef.setInput('node', node);
  const changes: ListNode[] = [];
  fixture.componentInstance.changed.subscribe((changed) => changes.push(changed));
  await fixture.whenStable();
  return { fixture, changes };
}

function element(fixture: ComponentFixture<ListInspector>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

function addChoice(fixture: ComponentFixture<ListInspector>): HTMLButtonElement | null {
  return element(fixture).querySelector<HTMLButtonElement>('.add-choice');
}

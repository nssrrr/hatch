import { ComponentFixture, TestBed } from '@angular/core/testing';
import { PublishCelebration } from './publish-celebration';

describe('PublishCelebration', () => {
  beforeEach(() => TestBed.configureTestingModule({ imports: [PublishCelebration] }));

  it('celebrates a first publish as a hatching', async () => {
    const { fixture } = await celebrate(1);
    expect(text(fixture, '.title')).toBe('Welcome Bot hatched!');
    expect(text(fixture, '.message')).toContain('answering on your WhatsApp number');
  });

  it('celebrates a later publish as a new version going live', async () => {
    const { fixture } = await celebrate(3);
    expect(text(fixture, '.title')).toBe('Welcome Bot v3 is live!');
    expect(text(fixture, '.message')).toContain('from their next message');
  });

  it('takes the focus when it opens, so Escape reaches it', async () => {
    const { fixture } = await celebrate(1);
    expect(document.activeElement).toBe(element(fixture).querySelector('.panel'));
  });

  it('closes from its button', async () => {
    const { fixture, closes } = await celebrate(1);
    element(fixture).querySelector<HTMLButtonElement>('.close-button')!.click();
    expect(closes.count).toBe(1);
  });

  it('closes on Escape', async () => {
    const { fixture, closes } = await celebrate(1);
    element(fixture).querySelector('.panel')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    expect(closes.count).toBe(1);
  });

  it('closes on a click outside the panel', async () => {
    const { fixture, closes } = await celebrate(1);
    element(fixture).querySelector<HTMLElement>('.backdrop')!.click();
    expect(closes.count).toBe(1);
  });
});

async function celebrate(version: number): Promise<{ fixture: ComponentFixture<PublishCelebration>; closes: { count: number } }> {
  const fixture = TestBed.createComponent(PublishCelebration);
  fixture.componentRef.setInput('botName', 'Welcome Bot');
  fixture.componentRef.setInput('version', version);
  const closes = { count: 0 };
  fixture.componentInstance.closed.subscribe(() => closes.count++);
  await fixture.whenStable();
  return { fixture, closes };
}

function element(fixture: ComponentFixture<PublishCelebration>): HTMLElement {
  return fixture.nativeElement as HTMLElement;
}

function text(fixture: ComponentFixture<PublishCelebration>, selector: string): string {
  return element(fixture).querySelector(selector)?.textContent?.trim() ?? '';
}

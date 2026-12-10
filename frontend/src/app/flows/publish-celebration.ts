import { afterNextRender, Component, computed, ElementRef, input, output, viewChild } from '@angular/core';
import { Mascot } from '../shared/mascot/mascot';

interface ConfettiPiece {
  left: number;
  delay: number;
  duration: number;
  turn: number;
  colour: string;
}

const CONFETTI_COUNT = 28;
const CONFETTI_COLOURS = ['var(--yolk)', 'var(--beak)', 'var(--robin)', 'var(--ember)', 'var(--focus)'];

// Spread by fixed steps rather than at random, so every celebration looks the same and tests see the same thing
const CONFETTI: ConfettiPiece[] = Array.from({ length: CONFETTI_COUNT }, (_, index) => confettiPiece(index));

// The moment a bot goes live: the egg rocks, cracks, and the bird pops out under a little confetti. The first version
// "hatches"; a later one is "live". Closed by its button, Escape or a click outside. It takes the focus when it opens,
// on the panel rather than the button, so no focus ring flashes up after a mouse click on Publish.
@Component({
  selector: 'hatch-publish-celebration',
  imports: [Mascot],
  templateUrl: './publish-celebration.html',
  styleUrl: './publish-celebration.scss',
  host: { '(keydown.escape)': 'close()' },
})
export class PublishCelebration {
  readonly botName = input.required<string>();
  readonly version = input.required<number>();
  readonly closed = output<void>();

  private readonly panel = viewChild.required<ElementRef<HTMLElement>>('panel');

  protected readonly confetti = CONFETTI;
  protected readonly title = computed(() => titleOf(this.botName(), this.version()));
  protected readonly message = computed(() => messageOf(this.version()));

  constructor() {
    afterNextRender(() => this.panel().nativeElement.focus());
  }

  protected close(): void {
    this.closed.emit();
  }
}

function titleOf(botName: string, version: number): string {
  if (version === 1) return `${botName} hatched!`;
  return `${botName} v${version} is live!`;
}

function messageOf(version: number): string {
  if (version === 1) return "It's answering on your WhatsApp number.";
  return 'Customers get this version from their next message.';
}

function confettiPiece(index: number): ConfettiPiece {
  return { left: (index * 37) % 100, delay: (index % 7) * 0.09, duration: 1.6 + (index % 5) * 0.25, turn: (index * 47) % 360, colour: CONFETTI_COLOURS[index % CONFETTI_COLOURS.length] };
}

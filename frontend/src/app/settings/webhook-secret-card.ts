import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { WebhookSecret } from './webhook-secret.models';
import { WebhookSecretService } from './webhook-secret.service';

const COPIED_FOR_MS = 2000;

// Where Rotate is: not asked, asking first, waiting on the engine, just done, or failed (the old secret still works)
type Rotation = 'idle' | 'confirming' | 'rotating' | 'rotated' | 'failed';
const HIDDEN = 'whsec_' + '•'.repeat(24);

// Settings' card for the secret a business checks its Webhook calls with: hidden until asked for, copied in one click,
// and rotated only after saying what that does to calls already on their way.
@Component({
  selector: 'hatch-webhook-secret-card',
  imports: [DatePipe],
  templateUrl: './webhook-secret-card.html',
  styleUrl: './webhook-secret-card.scss',
})
export class WebhookSecretCard {
  private readonly secretService = inject(WebhookSecretService);
  protected readonly secret = this.secretService.secret();

  protected readonly shown = signal(false);
  protected readonly copied = signal(false);
  protected readonly rotation = signal<Rotation>('idle');

  // hasValue() first: a resource that failed to load throws when its value is read
  protected readonly current = computed(() => (this.secret.hasValue() ? this.secret.value() : undefined));
  protected readonly display = computed(() => (this.shown() ? (this.current()?.secret ?? '') : HIDDEN));
  protected readonly showLabel = computed(() => (this.shown() ? 'Hide' : 'Show'));
  protected readonly copyLabel = computed(() => (this.copied() ? 'Copied' : 'Copy'));
  protected readonly isRotating = computed(() => this.rotation() === 'rotating');
  protected readonly confirming = computed(() => this.rotation() === 'confirming' || this.isRotating());
  protected readonly rotateLabel = computed(() => (this.isRotating() ? 'Rotating…' : 'Yes, rotate it'));

  protected toggleShown(): void {
    this.shown.update((shown) => !shown);
  }

  // If the browser won't let us write to the clipboard, the secret is shown so it can be copied by hand
  protected copy(): void {
    const current = this.current();
    if (!current) return;
    navigator.clipboard.writeText(current.secret).then(() => this.flashCopied(), () => this.shown.set(true));
  }

  protected askToRotate(): void {
    this.rotation.set('confirming');
  }

  protected keepThisOne(): void {
    this.rotation.set('idle');
  }

  protected rotate(): void {
    this.rotation.set('rotating');
    this.secretService.rotate().subscribe({ next: (rotated) => this.rotated(rotated), error: () => this.failedToRotate() });
  }

  private rotated(rotated: WebhookSecret): void {
    this.secret.set(rotated);
    this.shown.set(true);
    this.rotation.set('rotated');
  }

  private failedToRotate(): void {
    this.rotation.set('failed');
  }

  private flashCopied(): void {
    this.copied.set(true);
    setTimeout(() => this.copied.set(false), COPIED_FOR_MS);
  }
}

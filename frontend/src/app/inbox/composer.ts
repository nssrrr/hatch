import { Component, computed, input, output, signal } from '@angular/core';
import { replyTimeLeft } from './inbox-display';

// WhatsApp's limit for a text message
export const MAX_REPLY_LENGTH = 4096;

// The reply box under an open chat. Enter sends, Shift+Enter starts a new line, like any messaging app. Once WhatsApp's
// 24-hour window has closed, it says so instead: only templates may be sent then. Either way, a template can be picked.
@Component({
  selector: 'hatch-composer',
  templateUrl: './composer.html',
  styleUrl: './composer.scss',
})
export class Composer {
  readonly windowClosesAt = input.required<string | null>();
  readonly now = input.required<number>();
  readonly reply = output<string>();
  readonly pickTemplate = output<void>();

  protected readonly maxLength = MAX_REPLY_LENGTH;
  protected readonly text = signal('');
  protected readonly canSend = computed(() => this.text().trim().length > 0);
  protected readonly timeLeft = computed(() => replyTimeLeft(this.windowClosesAt(), this.now()));

  protected typed(event: Event): void {
    this.text.set((event.target as HTMLTextAreaElement).value);
  }

  protected keyPressed(event: KeyboardEvent): void {
    if (event.key !== 'Enter' || event.shiftKey) return;
    event.preventDefault();
    this.send();
  }

  protected submitted(event: SubmitEvent): void {
    event.preventDefault();
    this.send();
  }

  // Cleared straight away, so whatever is typed while this reply is on its way starts fresh
  private send(): void {
    const text = this.text().trim();
    if (!text) return;
    this.reply.emit(text);
    this.text.set('');
  }
}

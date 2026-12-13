import { DatePipe } from '@angular/common';
import { Component, computed, input, signal } from '@angular/core';
import { NewInvite } from './team.models';
import { inviteLink } from './team.service';

const COPIED_FOR_MS = 2000;

type CopyState = 'idle' | 'copied' | 'failed';

const COPY_LABELS: Record<CopyState, string> = { idle: 'Copy link', copied: 'Copied', failed: 'Copy link' };

// A new invite's link, shown once with Copy, since Hatch only keeps a fingerprint of it
@Component({
  selector: 'hatch-invite-ready',
  imports: [DatePipe],
  templateUrl: './invite-ready.html',
  styleUrl: './invite-ready.scss',
  host: { role: 'status' },
})
export class InviteReady {
  readonly created = input.required<NewInvite>();

  private readonly copyState = signal<CopyState>('idle');
  protected readonly link = computed(() => inviteLink(this.created().token));
  protected readonly copyLabel = computed(() => COPY_LABELS[this.copyState()]);
  protected readonly copyFailed = computed(() => this.copyState() === 'failed');

  // The link is on screen already, so if the browser won't copy it, the owner is told to copy it by hand
  protected copy(): void {
    navigator.clipboard.writeText(this.link()).then(() => this.flashCopied(), () => this.copyState.set('failed'));
  }

  private flashCopied(): void {
    this.copyState.set('copied');
    setTimeout(() => this.copyState.set('idle'), COPIED_FOR_MS);
  }
}

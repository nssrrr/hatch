import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal, WritableSignal } from '@angular/core';
import { initialsOf } from '../auth/auth.models';
import { Mascot } from '../shared/mascot/mascot';
import { TeamCard } from '../team/team-card';
import { WebhookSecretCard } from './webhook-secret-card';
import { ProblemDetail } from '../shared/problem-detail';
import { ConnectAccountRequest, WhatsAppAccount } from './whatsapp-account.models';
import { WhatsAppAccountsService } from './whatsapp-accounts.service';

const META_ID = /^\d+$/;

@Component({
  selector: 'hatch-settings-page',
  imports: [DatePipe, Mascot, TeamCard, WebhookSecretCard],
  templateUrl: './settings-page.html',
  styleUrl: './settings-page.scss',
})
export class SettingsPage {
  private readonly accountsService = inject(WhatsAppAccountsService);
  protected readonly accounts = this.accountsService.connectedAccounts();

  protected readonly phoneNumberId = signal('');
  protected readonly wabaId = signal('');
  protected readonly accessToken = signal('');
  protected readonly connecting = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly justConnected = signal<WhatsAppAccount | null>(null);
  private readonly formOpened = signal(false);

  // hasValue() first: a resource that failed to load throws when its value is read
  protected readonly hasNumbers = computed(() => this.accounts.hasValue() && this.accounts.value().length > 0);
  // The form is the empty state: it shows by itself once we know no number is connected
  protected readonly showForm = computed(() => this.accounts.status() === 'resolved' && (this.formOpened() || !this.hasNumbers()));
  protected readonly showConnectAnother = computed(() => this.hasNumbers() && !this.showForm());
  private readonly idsTyped = computed(() => this.phoneNumberId().trim() !== '' && this.wabaId().trim() !== '');
  protected readonly showIdsHint = computed(() => typedButWrong(this.phoneNumberId()) || typedButWrong(this.wabaId()));
  protected readonly canConnect = computed(() => this.idsTyped() && !this.showIdsHint() && this.accessToken().trim() !== '' && !this.connecting());
  protected readonly connectLabel = computed(() => (this.connecting() ? 'Checking with Meta…' : 'Connect number'));

  protected readonly initialsOf = initialsOf;

  protected update(field: WritableSignal<string>, event: Event): void {
    field.set((event.target as HTMLInputElement).value);
  }

  protected openForm(): void {
    this.justConnected.set(null);
    this.formOpened.set(true);
  }

  protected connect(event: SubmitEvent): void {
    event.preventDefault();
    if (!this.canConnect()) return;
    this.connecting.set(true);
    this.error.set(null);
    this.accountsService.connect(this.request()).subscribe({ next: (account) => this.connected(account), error: (failure: HttpErrorResponse) => this.failed(failure) });
  }

  private request(): ConnectAccountRequest {
    return { phoneNumberId: this.phoneNumberId().trim(), wabaId: this.wabaId().trim(), accessToken: this.accessToken().trim() };
  }

  // The token is cleared straight away: the page never holds on to it
  private connected(account: WhatsAppAccount): void {
    this.connecting.set(false);
    this.phoneNumberId.set('');
    this.wabaId.set('');
    this.accessToken.set('');
    this.formOpened.set(false);
    this.justConnected.set(account);
    this.accounts.reload();
  }

  private failed(failure: HttpErrorResponse): void {
    this.connecting.set(false);
    this.error.set(explain(failure));
  }
}

function typedButWrong(value: string): boolean {
  const trimmed = value.trim();
  return trimmed !== '' && !META_ID.test(trimmed);
}

function explain(failure: HttpErrorResponse): string {
  const detail = (failure.error as ProblemDetail | null)?.detail;
  if (detail) return detail;
  if (failure.status === 400) return "Those details don't look right. Both IDs are numbers, and the token can't be empty.";
  return "Couldn't connect the number just now. Try again in a minute.";
}

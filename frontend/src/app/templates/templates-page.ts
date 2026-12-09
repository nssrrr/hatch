import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { WhatsAppAccountsService } from '../settings/whatsapp-accounts.service';
import { Mascot } from '../shared/mascot/mascot';
import { ProblemDetail } from '../shared/problem-detail';
import { Template, TemplateSyncResult } from './templates.models';
import { TemplatesService } from './templates.service';

type StatusTone = 'good' | 'waiting' | 'bad' | 'quiet';

// Meta's statuses in the words the page uses. Anything Meta adds later shows as Meta writes it.
const STATUS_LABELS: Record<string, string> = { APPROVED: 'Approved', PENDING: 'In review', REJECTED: 'Rejected', PAUSED: 'Paused', DISABLED: 'Disabled' };
const STATUS_TONES: Record<string, StatusTone> = { APPROVED: 'good', PENDING: 'waiting', REJECTED: 'bad' };

@Component({
  selector: 'hatch-templates-page',
  imports: [Mascot, RouterLink],
  templateUrl: './templates-page.html',
  styleUrl: './templates-page.scss',
})
export class TemplatesPage {
  private readonly templatesService = inject(TemplatesService);
  protected readonly templates = this.templatesService.templates();
  // Templates belong to a business account, so the page needs to know whether a number is connected at all
  protected readonly accounts = inject(WhatsAppAccountsService).connectedAccounts();

  protected readonly syncing = signal(false);
  protected readonly syncError = signal<string | null>(null);
  private readonly lastSync = signal<TemplateSyncResult | null>(null);

  // hasValue() first: a resource that failed to load throws when its value is read
  protected readonly templateList = computed(() => (this.templates.hasValue() ? this.templates.value() : []));
  protected readonly hasNumbers = computed(() => this.accounts.hasValue() && this.accounts.value().length > 0);
  protected readonly noNumber = computed(() => this.accounts.status() === 'resolved' && !this.hasNumbers());
  protected readonly noTemplates = computed(() => this.hasNumbers() && this.templates.status() === 'resolved' && this.templateList().length === 0);
  protected readonly loadFailed = computed(() => this.templates.error() !== undefined || this.accounts.error() !== undefined);
  protected readonly syncSummary = computed(() => summarise(this.lastSync()));
  protected readonly syncLabel = computed(() => (this.syncing() ? 'Syncing…' : 'Sync now'));

  protected sync(): void {
    if (this.syncing()) return;
    this.syncing.set(true);
    this.syncError.set(null);
    this.lastSync.set(null);
    this.templatesService.sync().subscribe({ next: (result) => this.synced(result), error: (failure: HttpErrorResponse) => this.failed(failure) });
  }

  protected statusLabel(template: Template): string {
    return STATUS_LABELS[template.status] ?? template.status;
  }

  protected statusTone(template: Template): StatusTone {
    return STATUS_TONES[template.status] ?? 'quiet';
  }

  // UTILITY → Utility
  protected categoryLabel(template: Template): string {
    const category = template.category.toLowerCase();
    return category.charAt(0).toUpperCase() + category.slice(1);
  }

  private synced(result: TemplateSyncResult): void {
    this.syncing.set(false);
    this.lastSync.set(result);
    this.templates.reload();
  }

  private failed(failure: HttpErrorResponse): void {
    this.syncing.set(false);
    this.syncError.set(explain(failure));
  }
}

function summarise(result: TemplateSyncResult | null): string | null {
  if (!result) return null;
  const changes: string[] = [];
  if (result.added > 0) changes.push(`${result.added} new`);
  if (result.updated > 0) changes.push(`${result.updated} updated`);
  if (result.removed > 0) changes.push(`${result.removed} removed`);
  if (changes.length === 0) return 'All up to date. Nothing changed since the last sync.';
  return `Synced: ${changes.join(', ')}.`;
}

function explain(failure: HttpErrorResponse): string {
  const detail = (failure.error as ProblemDetail | null)?.detail;
  if (detail) return detail;
  return "Couldn't sync your templates just now. Try again in a minute.";
}

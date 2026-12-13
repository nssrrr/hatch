import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { timeAgo } from '../inbox/inbox-display';
import { WhatsAppAccount } from '../settings/whatsapp-account.models';
import { WhatsAppAccountsService } from '../settings/whatsapp-accounts.service';
import { Mascot } from '../shared/mascot/mascot';
import { ProblemDetail } from '../shared/problem-detail';
import { lastSyncedAt, matchesFilter, TEMPLATE_FILTERS, TemplateFilter } from './template-display';
import { TemplateCard } from './template-card';
import { RefusedBusinessAccount, Template, TemplateSyncResult } from './templates.models';
import { TemplatesService } from './templates.service';

// How often "Synced 5 min ago" is worked out again
const CLOCK_TICK_MS = 60_000;

@Component({
  selector: 'hatch-templates-page',
  imports: [Mascot, RouterLink, TemplateCard],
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
  protected readonly filter = signal<TemplateFilter>('all');
  private readonly lastSync = signal<TemplateSyncResult | null>(null);
  private readonly now = signal(Date.now());

  // hasValue() first: a resource that failed to load throws when its value is read
  protected readonly templateList = computed(() => (this.templates.hasValue() ? this.templates.value() : []));
  private readonly accountList = computed(() => (this.accounts.hasValue() ? this.accounts.value() : []));
  protected readonly hasNumbers = computed(() => this.accountList().length > 0);
  protected readonly noNumber = computed(() => this.accounts.status() === 'resolved' && !this.hasNumbers());
  protected readonly noTemplates = computed(() => this.hasNumbers() && this.templates.status() === 'resolved' && this.templateList().length === 0);
  protected readonly loadFailed = computed(() => this.templates.error() !== undefined || this.accounts.error() !== undefined);
  protected readonly syncSummary = computed(() => summarise(this.lastSync()));
  protected readonly refusals = computed(() => (this.lastSync()?.refused ?? []).map((refused) => explainRefusal(refused, this.accountList())));
  protected readonly syncLabel = computed(() => (this.syncing() ? 'Syncing…' : 'Sync now'));
  protected readonly syncedAgo = computed(() => syncedAgo(lastSyncedAt(this.templateList()), this.now()));

  protected readonly hasTemplates = computed(() => this.templateList().length > 0);
  protected readonly filters = computed(() => TEMPLATE_FILTERS.map((choice) => ({ ...choice, count: countMatching(this.templateList(), choice.filter), selected: choice.filter === this.filter() })));
  protected readonly shownTemplates = computed(() => this.templateList().filter((template) => matchesFilter(template, this.filter())));
  protected readonly noneInFilter = computed(() => this.hasTemplates() && this.shownTemplates().length === 0);

  constructor() {
    const clock = setInterval(() => this.now.set(Date.now()), CLOCK_TICK_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(clock));
  }

  protected sync(): void {
    if (this.syncing()) return;
    this.syncing.set(true);
    this.syncError.set(null);
    this.lastSync.set(null);
    this.templatesService.sync().subscribe({ next: (result) => this.synced(result), error: (failure: HttpErrorResponse) => this.failed(failure) });
  }

  protected showOnly(filter: TemplateFilter): void {
    this.filter.set(filter);
  }

  private synced(result: TemplateSyncResult): void {
    this.syncing.set(false);
    this.lastSync.set(result);
    this.now.set(Date.now());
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
  // With an account refused, the page can't know that account is up to date: its refusal says enough
  if (changes.length === 0 && result.refused.length > 0) return null;
  if (changes.length === 0) return 'All up to date. Nothing changed since the last sync.';
  return `Fresh from WhatsApp: ${changes.join(', ')}.`;
}

// Named by its number, the way Settings shows it: the page never shows business account IDs
function explainRefusal(refused: RefusedBusinessAccount, accounts: readonly WhatsAppAccount[]): string {
  const account = accounts.find((candidate) => candidate.wabaId === refused.wabaId);
  const name = account ? `${account.displayNumber} (${account.verifiedName})` : `business account ${refused.wabaId}`;
  const reason = refused.reason.endsWith('.') ? refused.reason : refused.reason + '.';
  return `Meta wouldn't share the templates of ${name}: ${reason} If its access token has expired, connect that number again in Settings with a new one.`;
}

function countMatching(templates: readonly Template[], filter: TemplateFilter): number {
  return templates.filter((template) => matchesFilter(template, filter)).length;
}

function syncedAgo(syncedAt: string | null, now: number): string | null {
  if (!syncedAt) return null;
  return 'Synced ' + timeAgo(syncedAt, now);
}

function explain(failure: HttpErrorResponse): string {
  const detail = (failure.error as ProblemDetail | null)?.detail;
  if (detail) return detail;
  return "Couldn't sync your templates just now. Try again in a minute.";
}

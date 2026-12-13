import { Component, computed, input } from '@angular/core';
import { rejectionSentence } from './template-display';
import { TemplatePreview } from './template-preview';
import { Template } from './templates.models';

type StatusTone = 'good' | 'waiting' | 'bad' | 'quiet';

// Meta's statuses in the words the page uses. Anything Meta adds later shows as Meta writes it.
const STATUS_LABELS: Record<string, string> = { APPROVED: 'Approved', PENDING: 'In review', REJECTED: 'Rejected', PAUSED: 'Paused', DISABLED: 'Disabled' };
const STATUS_TONES: Record<string, StatusTone> = { APPROVED: 'good', PENDING: 'waiting', REJECTED: 'bad' };

// One template on the Templates page: its name, status, language and category, its preview, and why Meta rejected it.
// The <li> is the component, so the page stays a plain list.
@Component({
  selector: 'li[hatch-template-card]',
  imports: [TemplatePreview],
  templateUrl: './template-card.html',
  styleUrl: './template-card.scss',
})
export class TemplateCard {
  readonly template = input.required<Template>();

  protected readonly statusLabel = computed(() => STATUS_LABELS[this.template().status] ?? this.template().status);
  protected readonly statusTone = computed(() => STATUS_TONES[this.template().status] ?? 'quiet');
  protected readonly categoryLabel = computed(() => capitalised(this.template().category));
  protected readonly rejection = computed(() => rejectionSentence(this.template()));
}

// UTILITY → Utility
function capitalised(category: string): string {
  const lower = category.toLowerCase();
  return lower.charAt(0).toUpperCase() + lower.slice(1);
}

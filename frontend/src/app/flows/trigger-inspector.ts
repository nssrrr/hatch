import { Component, computed, input, output, signal } from '@angular/core';
import { Keyword, KeywordMatch, TriggerNode } from './flow.models';

const MATCH_LABELS: Record<KeywordMatch, string> = { EXACT: 'is exactly', CONTAINS: 'contains' };

// Edits the trigger: the keywords that start the bot, and how each one matches
@Component({
  selector: 'hatch-trigger-inspector',
  templateUrl: './trigger-inspector.html',
  styleUrl: './trigger-inspector.scss',
})
export class TriggerInspector {
  readonly node = input.required<TriggerNode>();
  readonly changed = output<TriggerNode>();

  protected readonly matchLabels = MATCH_LABELS;
  protected readonly newKeywordMatch = signal<KeywordMatch>('EXACT');
  protected readonly hasKeywords = computed(() => this.node().keywords.length > 0);

  protected addKeyword(event: Event, field: HTMLInputElement): void {
    event.preventDefault();
    const trigger = this.node();
    const text = field.value.trim();
    if (!text) return;
    field.value = '';
    if (hasKeyword(trigger, text)) return;
    this.changed.emit({ ...trigger, keywords: [...trigger.keywords, { text, match: this.newKeywordMatch() }] });
  }

  protected toggleMatch(index: number): void {
    const trigger = this.node();
    const keywords = trigger.keywords.map((keyword, at) => (at === index ? { ...keyword, match: otherMatch(keyword.match) } : keyword));
    this.changed.emit({ ...trigger, keywords });
  }

  protected removeKeyword(index: number): void {
    const trigger = this.node();
    this.changed.emit({ ...trigger, keywords: trigger.keywords.filter((_, at) => at !== index) });
  }

  protected removeLabel(keyword: Keyword): string {
    return 'Remove ' + keyword.text;
  }

  protected setNewKeywordMatch(match: string): void {
    this.newKeywordMatch.set(match as KeywordMatch);
  }
}

// Matching ignores case, so "Hi" and "hi" are the same keyword
function hasKeyword(trigger: TriggerNode, text: string): boolean {
  const wanted = text.toLowerCase();
  return trigger.keywords.some((keyword) => keyword.text.toLowerCase() === wanted);
}

function otherMatch(match: KeywordMatch): KeywordMatch {
  return match === 'EXACT' ? 'CONTAINS' : 'EXACT';
}

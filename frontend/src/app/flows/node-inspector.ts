import { Component, computed, input, output, signal } from '@angular/core';
import { NODE_KINDS } from './flow-graph';
import { FlowNode, KeywordMatch, SendMessageNode, TriggerNode } from './flow.models';

// WhatsApp's limit for a text message
export const MAX_MESSAGE_LENGTH = 4096;

interface Insertable {
  token: string;
  label: string;
}

const INSERTABLES: Insertable[] = [
  { token: '{{contact.name}}', label: "Customer's name" },
  { token: '{{contact.phone}}', label: "Customer's number" },
];

const MATCH_LABELS: Record<KeywordMatch, string> = { EXACT: 'is exactly', CONTAINS: 'contains' };

// The side panel that edits the selected step. Each edit goes out as a whole new node; the builder page puts it in the draft.
@Component({
  selector: 'hatch-node-inspector',
  templateUrl: './node-inspector.html',
  styleUrl: './node-inspector.scss',
})
export class NodeInspector {
  readonly node = input.required<FlowNode>();
  // What the last refused Publish said about this step
  readonly problems = input<readonly string[]>([]);
  readonly changed = output<FlowNode>();
  readonly deleted = output<void>();

  protected readonly maxLength = MAX_MESSAGE_LENGTH;
  protected readonly messagePlaceholder = 'Hi {{contact.name}}! Thanks for writing to us.';
  protected readonly insertables = INSERTABLES;
  protected readonly matchLabels = MATCH_LABELS;
  protected readonly newKeywordMatch = signal<KeywordMatch>('EXACT');
  protected readonly kind = computed(() => NODE_KINDS[this.node().type]);
  protected readonly trigger = computed(() => asTrigger(this.node()));
  protected readonly sendMessage = computed(() => asSendMessage(this.node()));

  protected addKeyword(event: Event, field: HTMLInputElement): void {
    event.preventDefault();
    const trigger = this.trigger();
    const text = field.value.trim();
    if (!trigger || !text) return;
    field.value = '';
    if (hasKeyword(trigger, text)) return;
    this.changed.emit({ ...trigger, keywords: [...trigger.keywords, { text, match: this.newKeywordMatch() }] });
  }

  protected toggleMatch(index: number): void {
    const trigger = this.trigger();
    if (!trigger) return;
    const keywords = trigger.keywords.map((keyword, at) => (at === index ? { ...keyword, match: otherMatch(keyword.match) } : keyword));
    this.changed.emit({ ...trigger, keywords });
  }

  protected removeKeyword(index: number): void {
    const trigger = this.trigger();
    if (!trigger) return;
    this.changed.emit({ ...trigger, keywords: trigger.keywords.filter((_, at) => at !== index) });
  }

  protected setNewKeywordMatch(match: string): void {
    this.newKeywordMatch.set(match as KeywordMatch);
  }

  protected setText(text: string): void {
    const step = this.sendMessage();
    if (!step) return;
    this.changed.emit({ ...step, text });
  }

  // The insert buttons never take the focus, so the cursor stays in the message (009, Bugs fixed)
  protected keepFocusInMessage(event: MouseEvent): void {
    event.preventDefault();
  }

  // Puts the token where the cursor is (or over the selected text) straight away, in the text box itself, and leaves the
  // cursor just after it. Waiting for the next render to show it would lose whatever is typed in between.
  protected insert(textarea: HTMLTextAreaElement, token: string): void {
    const step = this.sendMessage();
    if (!step) return;
    textarea.setRangeText(token, textarea.selectionStart, textarea.selectionEnd, 'end');
    textarea.focus();
    this.changed.emit({ ...step, text: textarea.value });
  }
}

function asTrigger(node: FlowNode): TriggerNode | null {
  return node.type === 'trigger' ? node : null;
}

function asSendMessage(node: FlowNode): SendMessageNode | null {
  return node.type === 'sendMessage' ? node : null;
}

// Matching ignores case, so "Hi" and "hi" are the same keyword
function hasKeyword(trigger: TriggerNode, text: string): boolean {
  const wanted = text.toLowerCase();
  return trigger.keywords.some((keyword) => keyword.text.toLowerCase() === wanted);
}

function otherMatch(match: KeywordMatch): KeywordMatch {
  return match === 'EXACT' ? 'CONTAINS' : 'EXACT';
}

import { Component, computed, input, output, signal } from '@angular/core';
import { filledIn, mediaLabel, variableCount } from '../templates/template-display';
import { TemplatePreview } from '../templates/template-preview';
import { Template } from '../templates/templates.models';
import { TemplateMessage } from './inbox.models';

// Picks one of the business's approved templates for this chat, with a field for each variable and the message as the
// customer will get it. templates are the chat number's business account's: only those can go out from its number. A
// template with an image or other media at the top needs a file, which Hatch can't send yet.
@Component({
  selector: 'hatch-template-picker',
  imports: [TemplatePreview],
  templateUrl: './template-picker.html',
  styleUrl: './template-picker.scss',
})
export class TemplatePicker {
  readonly templates = input.required<Template[]>();
  readonly send = output<TemplateMessage>();
  readonly close = output<void>();

  protected readonly choices = computed(() => this.templates().filter((template) => template.status === 'APPROVED').map(choiceOf));
  protected readonly noChoices = computed(() => this.choices().length === 0);

  protected readonly picked = signal<Template | null>(null);
  protected readonly headerValues = signal<string[]>([]);
  protected readonly bodyValues = signal<string[]>([]);
  protected readonly canSend = computed(() => [...this.headerValues(), ...this.bodyValues()].every((value) => value.trim() !== ''));
  protected readonly headerFields = computed(() => fieldsOf(this.headerValues(), 'Header ', () => this.picked()?.header?.example ?? null));
  protected readonly bodyFields = computed(() => fieldsOf(this.bodyValues(), '', (index) => this.picked()?.bodyExamples[index] ?? null));

  protected pick(template: Template): void {
    this.picked.set(template);
    this.headerValues.set(blanks(variableCount(template.header?.text ?? null)));
    this.bodyValues.set(blanks(variableCount(template.body)));
  }

  protected back(): void {
    this.picked.set(null);
  }

  protected typedHeader(index: number, event: Event): void {
    this.headerValues.update((values) => withValue(values, index, event));
  }

  protected typedBody(index: number, event: Event): void {
    this.bodyValues.update((values) => withValue(values, index, event));
  }

  protected submitted(event: SubmitEvent): void {
    event.preventDefault();
    const template = this.picked();
    if (!template || !this.canSend()) return;
    const headerValues = this.headerValues().map((value) => value.trim());
    const bodyValues = this.bodyValues().map((value) => value.trim());
    this.send.emit({ name: template.name, language: template.language, headerValues, bodyValues, text: filledIn(template.body, bodyValues) });
  }
}

interface TemplateChoice {
  template: Template;
  needsFile: boolean;
  summary: string | null;
}

// One field per blank, labelled the way the template writes it ({{1}}), with Meta's example as the hint
interface BlankField {
  value: string;
  label: string;
  placeholder: string;
}

function choiceOf(template: Template): TemplateChoice {
  const needsFile = mediaLabel(template.header) !== null;
  return { template, needsFile, summary: needsFile ? 'Needs a file, coming later' : template.body };
}

function fieldsOf(values: string[], labelPrefix: string, exampleAt: (index: number) => string | null): BlankField[] {
  return values.map((value, index) => ({ value, label: `${labelPrefix}{{${index + 1}}}`, placeholder: 'e.g. ' + (exampleAt(index) ?? '') }));
}

function blanks(count: number): string[] {
  return Array.from({ length: count }, () => '');
}

function withValue(values: string[], index: number, event: Event): string[] {
  const value = (event.target as HTMLInputElement).value;
  return values.map((current, at) => (at === index ? value : current));
}

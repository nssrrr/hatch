import { Component, computed, inject, input, output } from '@angular/core';
import { fixedHeaderText, mediaLabel, variableCount } from '../templates/template-display';
import { TemplatePreview } from '../templates/template-preview';
import { Template } from '../templates/templates.models';
import { TemplatesService } from '../templates/templates.service';
import { MAX_VALUE_LENGTH, SendTemplateNode } from './flow.models';
import { MessageTextField } from './message-text-field';
import { VariableNameField } from './variable-name-field';

// One field for one of the template's blanks
interface ValueField {
  part: 'header' | 'body';
  index: number;
  label: string;
  placeholder: string;
  value: string;
}

// Edits a Send template node: one of the workspace's approved templates (a template with an image or other media at the
// top needs a file, which bots can't send yet), then a field per blank, which can use the customer's details and kept
// answers. Picking keeps a copy of the template's text and quick replies, so the engine never has to look it up. A
// template with quick replies can wait for a tap, and go a different way for each.
@Component({
  selector: 'hatch-send-template-inspector',
  imports: [MessageTextField, TemplatePreview, VariableNameField],
  templateUrl: './send-template-inspector.html',
  styleUrl: './send-template-inspector.scss',
})
export class SendTemplateInspector {
  readonly node = input.required<SendTemplateNode>();
  readonly variables = input<readonly string[]>([]);
  readonly changed = output<SendTemplateNode>();

  protected readonly maxLength = MAX_VALUE_LENGTH;

  private readonly templates = inject(TemplatesService).templates();

  protected readonly approvedTemplates = computed(() => this.templates.value().filter((template) => template.status === 'APPROVED' && !mediaLabel(template.header)));
  protected readonly noApprovedTemplates = computed(() => this.templates.status() === 'resolved' && this.approvedTemplates().length === 0);
  protected readonly picked = computed(() => this.approvedTemplates().find((template) => this.isPicked(template)) ?? null);
  // Picked before, but no longer approved or no longer synced: the connector would refuse it
  protected readonly gone = computed(() => this.templates.status() === 'resolved' && this.node().templateName.length > 0 && this.picked() === null);
  protected readonly fields = computed(() => valueFields(this.node(), this.picked()));

  protected isPicked(template: Template): boolean {
    return template.name === this.node().templateName && template.language === this.node().language;
  }

  protected pick(event: Event): void {
    const id = (event.target as HTMLSelectElement).value;
    const template = this.approvedTemplates().find((approved) => approved.id === id);
    if (!template) return;
    const header = fixedHeaderOrVariables(template);
    const body = template.body ?? '';
    const quickReplies = quickRepliesOf(template);
    const waitForTap = this.node().waitForTap && quickReplies.length > 0;
    this.changed.emit({ ...this.node(), templateName: template.name, language: template.language, header, body, headerValues: blanks(header), bodyValues: blanks(body), quickReplies, waitForTap, variable: waitForTap ? this.node().variable : '' });
  }

  // Turning waiting off drops the name, since nothing is kept then
  protected setWaitForTap(waitForTap: boolean): void {
    this.changed.emit({ ...this.node(), waitForTap, variable: waitForTap ? this.node().variable : '' });
  }

  protected setVariable(variable: string): void {
    this.changed.emit({ ...this.node(), variable });
  }

  protected setValue(field: ValueField, value: string): void {
    const node = this.node();
    if (field.part === 'header') {
      this.changed.emit({ ...node, headerValues: replaced(node.headerValues, field.index, value) });
      return;
    }
    this.changed.emit({ ...node, bodyValues: replaced(node.bodyValues, field.index, value) });
  }
}

// The header's text, variables and all: fixedHeaderText leaves out a header with variables, which is the one that needs values
function fixedHeaderOrVariables(template: Template): string | null {
  const header = template.header;
  if (!header || header.format !== 'TEXT') return null;
  return fixedHeaderText(header) ?? header.text;
}

function quickRepliesOf(template: Template): string[] {
  return template.buttons.filter((button) => button.type === 'QUICK_REPLY').map((button) => button.text);
}

function blanks(text: string | null): string[] {
  return Array.from({ length: variableCount(text) }, () => '');
}

function replaced(values: readonly string[], index: number, value: string): string[] {
  return values.map((old, at) => (at === index ? value : old));
}

function valueFields(node: SendTemplateNode, template: Template | null): ValueField[] {
  const headerExample = template?.header?.example ?? '';
  const header = node.headerValues.map((value, index) => field('header', index, value, headerExample));
  const body = node.bodyValues.map((value, index) => field('body', index, value, template?.bodyExamples[index] ?? ''));
  return [...header, ...body];
}

function field(part: 'header' | 'body', index: number, value: string, example: string): ValueField {
  const where = part === 'header' ? 'Header' : 'Message';
  const placeholder = example ? 'e.g. ' + example : '';
  return { part, index, label: where + ' {{' + (index + 1) + '}}', placeholder, value };
}

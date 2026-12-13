import { Component, computed, input } from '@angular/core';
import { headerParts, mediaLabel, previewButton, previewParts } from './template-display';
import { Template } from './templates.models';

// The template as the customer's phone would show it: a chat bubble with the header, the body with each variable filled
// in from its example, and the footer, then the buttons under it. Given values, it shows those instead of the examples,
// as the template picker does while the agent types.
@Component({
  selector: 'hatch-template-preview',
  templateUrl: './template-preview.html',
  styleUrl: './template-preview.scss',
})
export class TemplatePreview {
  readonly template = input.required<Template>();
  readonly headerValues = input<readonly string[] | null>(null);
  readonly bodyValues = input<readonly string[] | null>(null);

  protected readonly media = computed(() => mediaLabel(this.template().header));
  protected readonly mediaAriaLabel = computed(() => this.media() + ' header');
  protected readonly header = computed(() => headerParts(this.template().header, this.headerValues()));
  protected readonly body = computed(() => previewParts(this.template().body, this.bodyValues() ?? this.template().bodyExamples));
  protected readonly buttons = computed(() => this.template().buttons.map(previewButton));
}

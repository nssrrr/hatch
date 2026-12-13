import { Component, computed, input, output } from '@angular/core';
import { MAX_WEBHOOK_SAVES, WebhookNode, WebhookSave } from './flow.models';

// Edits a Webhook node: the address of the business's system, and the values to keep from its answer. Publishing checks
// it's a full https:// address and each save has a place and a name; the engine checks where the address leads on every
// call.
@Component({
  selector: 'hatch-webhook-inspector',
  templateUrl: './webhook-inspector.html',
  styleUrl: './webhook-inspector.scss',
})
export class WebhookInspector {
  readonly node = input.required<WebhookNode>();
  readonly changed = output<WebhookNode>();

  protected readonly placeholder = 'https://example.com/orders';
  // These two are fields because their {{ }} and { } can't be typed in the template as text
  protected readonly sentExample = '{ "bot": {…}, "contact": { "name", "phone" }, "variables": {…} }';
  protected readonly statusExample = '"Your order is {{vars.status}}"';
  protected readonly canAddSave = computed(() => this.node().saves.length < MAX_WEBHOOK_SAVES);

  protected setUrl(url: string): void {
    this.changed.emit({ ...this.node(), url });
  }

  protected addSave(): void {
    this.changed.emit({ ...this.node(), saves: [...this.node().saves, { path: '', variable: '' }] });
  }

  protected removeSave(index: number): void {
    this.changed.emit({ ...this.node(), saves: this.node().saves.filter((_, at) => at !== index) });
  }

  protected setPath(index: number, path: string): void {
    this.changeSave(index, { ...this.node().saves[index], path });
  }

  protected setVariable(index: number, variable: string): void {
    this.changeSave(index, { ...this.node().saves[index], variable });
  }

  protected pathLabel(index: number): string {
    return 'Where value ' + (index + 1) + ' is in the answer';
  }

  protected nameLabel(index: number): string {
    return 'Name for value ' + (index + 1);
  }

  protected removeLabel(save: WebhookSave): string {
    return save.variable.trim() ? 'Stop saving ' + save.variable : 'Remove this value';
  }

  private changeSave(index: number, changed: WebhookSave): void {
    this.changed.emit({ ...this.node(), saves: this.node().saves.map((save, at) => (at === index ? changed : save)) });
  }
}

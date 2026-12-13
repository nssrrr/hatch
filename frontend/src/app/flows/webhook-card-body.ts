import { Component, computed, input } from '@angular/core';
import { WebhookNode } from './flow.models';

// The host a Webhook calls, "example.com", or null while its address isn't a web address yet
export function webhookHost(node: WebhookNode): string | null {
  const url = node.url.trim();
  if (!URL.canParse(url)) return null;
  const host = new URL(url).host;
  return host || null;
}

// What a Webhook card shows under its title: which system it calls, and the names it keeps from the answer
@Component({
  selector: 'hatch-webhook-card-body',
  templateUrl: './webhook-card-body.html',
  styleUrl: './webhook-card-body.scss',
})
export class WebhookCardBody {
  readonly node = input.required<WebhookNode>();

  protected readonly host = computed(() => webhookHost(this.node()));
  protected readonly keeps = computed(() => this.node().saves.map((save) => save.variable.trim()).filter((name) => name.length > 0));
}

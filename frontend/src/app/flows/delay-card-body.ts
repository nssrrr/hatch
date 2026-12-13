import { Component, computed, input } from '@angular/core';
import { DelayNode, DelayUnit } from './flow.models';

const UNIT_WORDS: Record<DelayUnit, { one: string; many: string }> = { MINUTES: { one: 'minute', many: 'minutes' }, HOURS: { one: 'hour', many: 'hours' } };

// "5 minutes", "1 hour": how long a Delay waits, in words
export function delayLabel(node: DelayNode): string {
  const words = UNIT_WORDS[node.unit];
  return `${node.amount} ${node.amount === 1 ? words.one : words.many}`;
}

// What a Delay card shows under its title: how long the bot waits before the next step
@Component({
  selector: 'hatch-delay-card-body',
  templateUrl: './delay-card-body.html',
  styleUrl: './delay-card-body.scss',
})
export class DelayCardBody {
  readonly node = input.required<DelayNode>();

  protected readonly label = computed(() => delayLabel(this.node()));
}

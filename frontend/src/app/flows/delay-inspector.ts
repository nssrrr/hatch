import { Component, computed, input, output } from '@angular/core';
import { DelayNode, DelayUnit } from './flow.models';

// Edits a Delay node: how many minutes or hours the bot waits. The checks (1 minute to 24 hours) run when it's published.
@Component({
  selector: 'hatch-delay-inspector',
  templateUrl: './delay-inspector.html',
  styleUrl: './delay-inspector.scss',
})
export class DelayInspector {
  readonly node = input.required<DelayNode>();
  readonly changed = output<DelayNode>();

  // 24 hours either way; publishing checks it too
  protected readonly maxAmount = computed(() => (this.node().unit === 'HOURS' ? 24 : 1440));

  protected readonly units: { unit: DelayUnit; label: string }[] = [{ unit: 'MINUTES', label: 'minutes' }, { unit: 'HOURS', label: 'hours' }];

  // An empty or unreadable box counts as 0, which publishing refuses with a hint
  protected setAmount(text: string): void {
    const amount = Number.parseInt(text, 10);
    this.changed.emit({ ...this.node(), amount: Number.isNaN(amount) ? 0 : amount });
  }

  protected setUnit(unit: string): void {
    this.changed.emit({ ...this.node(), unit: unit as DelayUnit });
  }
}

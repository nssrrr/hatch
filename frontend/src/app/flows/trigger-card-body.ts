import { Component, computed, input } from '@angular/core';
import { TriggerNode } from './flow.models';

// What the trigger's card shows under its title: the keywords that start the bot
@Component({
  selector: 'hatch-trigger-card-body',
  templateUrl: './trigger-card-body.html',
  styleUrl: './trigger-card-body.scss',
})
export class TriggerCardBody {
  readonly node = input.required<TriggerNode>();

  protected readonly hasKeywords = computed(() => this.node().keywords.length > 0);
}

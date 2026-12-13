import { Component, computed, input } from '@angular/core';
import { comparesWithValue, operatorLabel } from './step-choices';
import { ConditionNode } from './flow.models';

// What a Condition card shows under its title: the check as a short sentence, "guests is more than 8"
@Component({
  selector: 'hatch-condition-card-body',
  templateUrl: './condition-card-body.html',
  styleUrl: './condition-card-body.scss',
})
export class ConditionCardBody {
  readonly node = input.required<ConditionNode>();

  protected readonly hasVariable = computed(() => this.node().variable.length > 0);
  protected readonly operator = computed(() => operatorLabel(this.node().operator));
  // Nothing for "is empty" and "isn't empty", which compare with nothing
  protected readonly shownValue = computed(() => (comparesWithValue(this.node().operator) ? this.node().value : ''));
}

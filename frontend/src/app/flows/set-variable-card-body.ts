import { Component, computed, input } from '@angular/core';
import { SetVariableNode } from './flow.models';

// What a Set variable card shows under its title: the name, then the value it keeps, "greeting = Hello {{contact.name}}"
@Component({
  selector: 'hatch-set-variable-card-body',
  templateUrl: './set-variable-card-body.html',
  styleUrl: './set-variable-card-body.scss',
})
export class SetVariableCardBody {
  readonly node = input.required<SetVariableNode>();

  protected readonly hasVariable = computed(() => this.node().variable.length > 0);
}

import { Component, computed, input } from '@angular/core';
import { ButtonsNode } from './flow.models';

// What a Buttons card shows under its title: the message, shaped like the bubble the customer gets, with its buttons
@Component({
  selector: 'hatch-buttons-card-body',
  templateUrl: './buttons-card-body.html',
  styleUrl: './buttons-card-body.scss',
})
export class ButtonsCardBody {
  readonly node = input.required<ButtonsNode>();

  protected readonly hasText = computed(() => this.node().text.length > 0);
}

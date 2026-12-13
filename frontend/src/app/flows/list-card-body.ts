import { Component, computed, input } from '@angular/core';
import { ListNode } from './flow.models';

// What a List card shows under its title: the message as a bubble, the button that opens the list, and its choices
@Component({
  selector: 'hatch-list-card-body',
  templateUrl: './list-card-body.html',
  styleUrl: './buttons-card-body.scss',
})
export class ListCardBody {
  readonly node = input.required<ListNode>();

  protected readonly hasText = computed(() => this.node().text.length > 0);
}

import { Component, computed, input } from '@angular/core';
import { HandOverNode } from './flow.models';

// What a Hand over card shows under its title: that the team takes over from here, and the note for them if there is one
@Component({
  selector: 'hatch-hand-over-card-body',
  templateUrl: './hand-over-card-body.html',
  styleUrl: './hand-over-card-body.scss',
})
export class HandOverCardBody {
  readonly node = input.required<HandOverNode>();

  protected readonly hasNote = computed(() => this.node().note.trim().length > 0);
}

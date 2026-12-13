import { Component, computed, input } from '@angular/core';
import { Progress } from './activity.models';
import { badgeTilesOf } from './progress-display';

// Every badge: earned ones in colour with the day, the rest greyed out with how to earn them
@Component({
  selector: 'hatch-badge-shelf',
  templateUrl: './badge-shelf.html',
  styleUrl: './badge-shelf.scss',
})
export class BadgeShelf {
  readonly progress = input.required<Progress>();

  protected readonly tiles = computed(() => badgeTilesOf(this.progress()));
  protected readonly earnedCount = computed(() => this.tiles().filter((tile) => tile.earned).length);
}

import { Component, computed, DestroyRef, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Mascot } from '../shared/mascot/mascot';
import { ActivityItemView } from './activity-item';
import { BadgeShelf } from './badge-shelf';
import { ChecklistPanel } from './checklist-panel';
import { ChecklistStep } from './activity.models';
import { isChecklistDone } from './progress-display';
import { ActivityNumbers } from './activity.models';
import { ActivityService } from './activity.service';

interface NumberTile {
  label: string;
  value: string;
}

// "5 min ago" moves on once a minute
const CLOCK_TICK_MS = 60_000;

// The workspace's home: what happened lately, newest first. Read on every visit; nothing updates live.
@Component({
  selector: 'hatch-dashboard-page',
  imports: [ActivityItemView, BadgeShelf, ChecklistPanel, Mascot, RouterLink],
  templateUrl: './dashboard-page.html',
  styleUrl: './dashboard-page.scss',
})
export class DashboardPage {
  private readonly activity = inject(ActivityService);

  protected readonly feed = this.activity.feed();
  private readonly numbers = this.activity.numbers();
  private readonly progressResource = this.activity.progress();
  protected readonly now = signal(Date.now());

  // hasValue() first: a resource that failed to load throws when its value is read
  protected readonly items = computed(() => (this.feed.hasValue() ? this.feed.value() : []));
  protected readonly isQuiet = computed(() => this.feed.status() === 'resolved' && this.items().length === 0);
  protected readonly hasItems = computed(() => this.items().length > 0);
  protected readonly loadFailed = computed(() => this.feed.error() !== undefined);
  // Shown with the feed only: a quiet nest has nothing to count yet. If the numbers fail, the feed still shows.
  protected readonly tiles = computed(() => (this.numbers.hasValue() && this.hasItems() ? tilesOf(this.numbers.value()) : []));
  protected readonly hasTiles = computed(() => this.tiles().length > 0);
  // The side panels only show once progress has loaded; if it fails, the feed still shows
  protected readonly progress = computed(() => (this.progressResource.hasValue() ? this.progressResource.value() : undefined));
  // Gone once every step is done
  protected readonly checklist = computed((): ChecklistStep[] | undefined => {
    const progress = this.progress();
    if (!progress || isChecklistDone(progress)) return undefined;
    return progress.checklist;
  });

  constructor() {
    const clock = setInterval(() => this.now.set(Date.now()), CLOCK_TICK_MS);
    inject(DestroyRef).onDestroy(() => clearInterval(clock));
  }
}

function tilesOf(numbers: ActivityNumbers): NumberTile[] {
  return [
    { label: 'Live bots', value: numbers.liveFlows.toLocaleString() },
    { label: 'Messages this week', value: numbers.messagesReceived.toLocaleString() },
    { label: 'Chats finished this week', value: numbers.runsCompleted.toLocaleString() },
  ];
}

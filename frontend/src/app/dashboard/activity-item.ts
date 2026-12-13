import { Component, computed, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { initialsOf } from '../auth/auth.models';
import { timeAgo } from '../inbox/inbox-display';
import { Mascot } from '../shared/mascot/mascot';
import { actorOf, hasActor, sentenceOf, toneOf } from './activity-display';
import { ActivityItem } from './activity.models';

// One line of the dashboard's feed: who or what, the sentence, and when. A bot's name opens it in the builder.
@Component({
  selector: 'li[hatch-activity-item]',
  imports: [Mascot, RouterLink],
  templateUrl: './activity-item.html',
  styleUrl: './activity-item.scss',
  host: { '[attr.data-tone]': 'tone()' },
})
export class ActivityItemView {
  readonly item = input.required<ActivityItem>();
  // Date.now() from the page's clock, so "5 min ago" moves on
  readonly now = input.required<number>();

  protected readonly sentence = computed(() => sentenceOf(this.item()));
  protected readonly tone = computed(() => toneOf(this.item()));
  protected readonly hasActor = computed(() => hasActor(this.item()));
  protected readonly initials = computed(() => initialsOf(actorOf(this.item())));
  protected readonly version = computed(() => versionLabel(this.item().details.version));
  protected readonly when = computed(() => timeAgo(this.item().occurredAt, this.now()));
}

function versionLabel(version: number | undefined): string | null {
  if (version === undefined) return null;
  return `version ${version}`;
}

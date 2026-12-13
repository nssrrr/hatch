import { Component, input, output } from '@angular/core';
import { InviteRow } from './team-display';

// One pending invite on the Team card, with New link and Revoke for the owner. The card does the requests when this
// says which was pressed.
@Component({
  selector: 'li[hatch-team-invite]',
  templateUrl: './team-invite-item.html',
  styleUrl: './team-invite-item.scss',
  host: { class: 'invited', '[class.expired]': 'row().invite.expired' },
})
export class TeamInviteItem {
  readonly row = input.required<InviteRow>();
  readonly canManage = input(false);
  readonly busy = input(false);
  readonly newLink = output<void>();
  readonly revoke = output<void>();
}

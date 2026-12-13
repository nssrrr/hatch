import { Component, computed, input, output, signal } from '@angular/core';
import { MemberAction, MemberRow } from './team-display';

interface ActionText {
  button: string;
  question: (name: string) => string;
  confirm: string;
  busy: string;
  cancel: string;
}

// Someone is removed within a minute, not at once: the gateway keeps a confirmed membership that long
const ACTION_TEXTS: Record<MemberAction, ActionText> = {
  remove: { button: 'Remove', question: (name) => `Remove ${name} from the team? They lose access to this workspace within a minute.`, confirm: 'Yes, remove', busy: 'Removing…', cancel: 'Cancel' },
  leave: { button: 'Leave', question: () => 'Leave this workspace? You’ll need a new invite to come back.', confirm: 'Yes, leave', busy: 'Leaving…', cancel: 'Stay' },
};

// One person on the Team card, with Remove or Leave behind a confirm when the viewer may do that. The card does the
// removing when this says it's confirmed.
@Component({
  selector: 'li[hatch-team-member]',
  templateUrl: './team-member-item.html',
  styleUrl: './team-member-item.scss',
  host: { class: 'person' },
})
export class TeamMemberItem {
  readonly member = input.required<MemberRow>();
  readonly busy = input(false);
  readonly confirmed = output<void>();

  protected readonly confirming = signal(false);
  private readonly texts = computed(() => {
    const action = this.member().action;
    return action ? ACTION_TEXTS[action] : null;
  });
  protected readonly actionLabel = computed(() => this.texts()?.button ?? '');
  protected readonly question = computed(() => this.texts()?.question(this.member().name) ?? '');
  protected readonly confirmLabel = computed(() => (this.busy() ? this.texts()?.busy : this.texts()?.confirm) ?? '');
  protected readonly cancelLabel = computed(() => this.texts()?.cancel ?? '');
  protected readonly canAct = computed(() => this.texts() !== null && !this.confirming());

  protected ask(): void {
    this.confirming.set(true);
  }

  protected cancel(): void {
    this.confirming.set(false);
  }
}

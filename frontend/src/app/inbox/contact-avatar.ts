import { Component, computed, input } from '@angular/core';
import { avatarText, avatarTone } from './inbox-display';
import { Conversation } from './inbox.models';

// A contact's initials in a coloured circle. The same contact always gets the same colour.
@Component({
  selector: 'hatch-contact-avatar',
  template: '{{ text() }}',
  styleUrl: './contact-avatar.scss',
  host: { 'aria-hidden': 'true', '[class]': "'tone-' + tone()" },
})
export class ContactAvatar {
  readonly conversation = input.required<Conversation>();

  protected readonly text = computed(() => avatarText(this.conversation()));
  protected readonly tone = computed(() => avatarTone(this.conversation().contactWaId));
}

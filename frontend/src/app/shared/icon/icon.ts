import { Component, input } from '@angular/core';

export type IconName = 'dashboard' | 'flows' | 'inbox' | 'templates' | 'settings' | 'status' | 'sun' | 'moon' | 'sign-out' | 'collapse' | 'expand';

@Component({
  selector: 'hatch-icon',
  templateUrl: './icon.html',
  styleUrl: './icon.scss',
  host: { 'aria-hidden': 'true' },
})
export class Icon {
  readonly name = input.required<IconName>();
}

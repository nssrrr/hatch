import { Component, input } from '@angular/core';
import { Mascot } from '../shared/mascot/mascot';

// Placeholder for sections that aren't built yet. The text comes from the route's data in app.routes.ts.
@Component({
  selector: 'hatch-coming-soon-page',
  imports: [Mascot],
  templateUrl: './coming-soon-page.html',
  styleUrl: './coming-soon-page.scss',
})
export class ComingSoonPage {
  readonly pageTitle = input.required<string>();
  readonly heading = input.required<string>();
  readonly body = input.required<string>();
}

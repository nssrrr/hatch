import { Component, input } from '@angular/core';

export type MascotPose = 'hatched' | 'egg' | 'cracked';

// The Hatch bird. "hatched" is the chick peeking out of its shell, "egg" is waiting to hatch, "cracked" means something went wrong.
@Component({
  selector: 'hatch-mascot',
  templateUrl: './mascot.html',
  styleUrl: './mascot.scss',
  host: { 'aria-hidden': 'true' },
})
export class Mascot {
  readonly pose = input<MascotPose>('hatched');
}

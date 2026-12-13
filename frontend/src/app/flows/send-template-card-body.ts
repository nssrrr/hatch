import { Component, computed, input } from '@angular/core';
import { filledIn } from '../templates/template-display';
import { SendTemplateNode } from './flow.models';

// What a Send template card shows under its title: which template, then its message with the values as they're set
@Component({
  selector: 'hatch-send-template-card-body',
  templateUrl: './send-template-card-body.html',
  styleUrl: './send-template-card-body.scss',
})
export class SendTemplateCardBody {
  readonly node = input.required<SendTemplateNode>();

  protected readonly picked = computed(() => this.node().templateName.length > 0);
  // A blank not filled in yet shows as written, {{2}}
  protected readonly message = computed(() => filledIn(this.node().body, this.node().bodyValues.map((value, index) => value || '{{' + (index + 1) + '}}')));
}

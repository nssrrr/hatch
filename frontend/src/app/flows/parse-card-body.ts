import { Component, computed, input } from '@angular/core';
import { parseKindLabel } from './step-choices';
import { ParseNode } from './flow.models';

// What a Parse card shows under its title: "Finds a number in guests, kept as guests"
@Component({
  selector: 'hatch-parse-card-body',
  templateUrl: './parse-card-body.html',
  styleUrl: './parse-card-body.scss',
})
export class ParseCardBody {
  readonly node = input.required<ParseNode>();

  protected readonly hasSource = computed(() => this.node().source.length > 0);
  protected readonly kind = computed(() => parseKindLabel(this.node().kind));
}

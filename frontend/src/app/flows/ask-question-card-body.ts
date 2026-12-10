import { Component, computed, input } from '@angular/core';
import { AskQuestionNode } from './flow.models';

// What an Ask question card shows under its title: the question as the customer's bubble shows it, and the mark that
// says the bot stops here until the customer answers
@Component({
  selector: 'hatch-ask-question-card-body',
  templateUrl: './ask-question-card-body.html',
  styleUrl: './ask-question-card-body.scss',
})
export class AskQuestionCardBody {
  readonly node = input.required<AskQuestionNode>();

  protected readonly hasText = computed(() => this.node().text.length > 0);
  protected readonly hasVariable = computed(() => this.node().variable.length > 0);
}

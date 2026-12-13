import { ConditionOperator, ParseKind } from './flow.models';

// The fixed choices a Condition and a Parse offer, with the words the builder shows for them. They match flow-engine's
// ConditionStep and ParseStep, and platform-service's FlowChecker.

export interface OperatorChoice {
  operator: ConditionOperator;
  // Reads as the middle of a sentence: "guests is more than 8"
  label: string;
}

export interface ParseKindChoice {
  kind: ParseKind;
  // Reads as the middle of a sentence: "Finds a number in guests"
  label: string;
  // What counts, as flow-engine's ParseStep reads it
  rules: string[];
}

export const CONDITION_OPERATORS: OperatorChoice[] = [
  { operator: 'IS', label: 'is' },
  { operator: 'IS_NOT', label: 'is not' },
  { operator: 'CONTAINS', label: 'contains' },
  { operator: 'GREATER_THAN', label: 'is more than' },
  { operator: 'LESS_THAN', label: 'is less than' },
  { operator: 'IS_EMPTY', label: 'is empty' },
  { operator: 'IS_NOT_EMPTY', label: "isn't empty" },
];

const OPERATOR_LABELS = Object.fromEntries(CONDITION_OPERATORS.map((choice) => [choice.operator, choice.label])) as Record<ConditionOperator, string>;

export function operatorLabel(operator: ConditionOperator): string {
  return OPERATOR_LABELS[operator];
}

// Whether a Condition compares the answer with something, as platform-service's FlowChecker asks
export function comparesWithValue(operator: ConditionOperator): boolean {
  return operator !== 'IS_EMPTY' && operator !== 'IS_NOT_EMPTY';
}

export function comparesNumbers(operator: ConditionOperator): boolean {
  return operator === 'GREATER_THAN' || operator === 'LESS_THAN';
}

export const PARSE_KINDS: ParseKindChoice[] = [
  { kind: 'NUMBER', label: 'a number', rules: ['The first number in the answer: "we\'ll be 4 of us" is 4.', 'Thousands with commas: "1,200" is 1200. Decimals with a point: "2.5".'] },
  { kind: 'EMAIL', label: 'an email', rules: ['The first email address in the answer, like sam@example.com.'] },
  { kind: 'YES_NO', label: 'a yes or no', rules: ['Yes: yes, y, yeah, yep, yup, sure, ok, okay. No: no, n, nope, nah.', 'The first of those words counts, whole words only.', '"not" before them means it isn\'t clear, so "not sure" isn\'t found.'] },
];

const PARSE_KIND_LABELS = Object.fromEntries(PARSE_KINDS.map((choice) => [choice.kind, choice.label])) as Record<ParseKind, string>;

export function parseKindLabel(kind: ParseKind): string {
  return PARSE_KIND_LABELS[kind];
}

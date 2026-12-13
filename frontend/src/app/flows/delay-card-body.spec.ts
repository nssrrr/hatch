import { delayLabel } from './delay-card-body';
import { DelayNode } from './flow.models';

function delay(amount: number, unit: DelayNode['unit']): DelayNode {
  return { id: 'd1', type: 'delay', position: { x: 0, y: 0 }, amount, unit };
}

describe('delayLabel', () => {
  it('counts minutes', () => {
    expect(delayLabel(delay(5, 'MINUTES'))).toBe('5 minutes');
  });

  it('says one hour without a plural', () => {
    expect(delayLabel(delay(1, 'HOURS'))).toBe('1 hour');
  });
});

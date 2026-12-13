import { filledIn, headerParts, lastSyncedAt, matchesFilter, mediaLabel, previewButton, previewParts, rejectionSentence, variableCount } from './template-display';
import { Template } from './templates.models';

const ORDER_READY: Template = { id: 't1', wabaId: 'w1', name: 'order_ready', language: 'en_US', category: 'UTILITY', status: 'APPROVED', rejectedReason: null, header: null, body: 'Hi {{1}}, your order {{2}} is ready', bodyExamples: ['Robin', '#1042'], footer: null, buttons: [], syncedAt: '2026-12-10T10:00:00Z' };

describe('previewParts', () => {
  it('fills each variable with its example, in order', () => {
    const expected = [{ text: 'Hi ', variable: false }, { text: 'Robin', variable: true }, { text: ', your order ', variable: false }, { text: '#1042', variable: true }, { text: ' is ready', variable: false }];
    expect(previewParts(ORDER_READY.body, ORDER_READY.bodyExamples)).toEqual(expected);
  });

  it('shows a variable with no example as written', () => {
    expect(previewParts('{{1}} and {{2}}', ['Sam'])).toEqual([{ text: 'Sam', variable: true }, { text: ' and ', variable: false }, { text: '{{2}}', variable: true }]);
  });

  it('has nothing to show without text', () => {
    expect(previewParts(null, [])).toEqual([]);
  });
});

describe('headers', () => {
  it('fills a text header with its example', () => {
    expect(headerParts({ format: 'TEXT', text: 'Order {{1}}', example: '#1042' })).toEqual([{ text: 'Order ', variable: false }, { text: '#1042', variable: true }]);
    expect(mediaLabel({ format: 'TEXT', text: 'Order {{1}}', example: '#1042' })).toBeNull();
  });

  it('names a media header by its kind instead of showing text', () => {
    expect(mediaLabel({ format: 'IMAGE', text: null, example: null })).toBe('Image');
    expect(headerParts({ format: 'IMAGE', text: null, example: null })).toEqual([]);
  });
});

describe('previewButton', () => {
  it('says where a link or a phone button goes', () => {
    expect(previewButton({ type: 'URL', text: 'See the menu', url: 'https://example.com/menu', phoneNumber: null }).hint).toBe('Opens https://example.com/menu');
    expect(previewButton({ type: 'PHONE_NUMBER', text: 'Call the gym', url: null, phoneNumber: '15550100002' }).hint).toBe('Calls 15550100002');
  });

  it('says a quick reply comes back as the customer’s answer', () => {
    expect(previewButton({ type: 'QUICK_REPLY', text: 'On my way', url: null, phoneNumber: null }).hint).toContain('“On my way” back');
  });
});

describe('rejectionSentence', () => {
  it('explains Meta’s reason as a sentence', () => {
    expect(rejectionSentence({ ...ORDER_READY, status: 'REJECTED', rejectedReason: 'PROMOTIONAL' })).toBe('It reads like marketing, but its category isn’t Marketing.');
  });

  it('still says something for a reason it doesn’t know, or none', () => {
    expect(rejectionSentence({ ...ORDER_READY, status: 'REJECTED', rejectedReason: 'NEW_REASON' })).toBe('Meta’s reason: new reason.');
    expect(rejectionSentence({ ...ORDER_READY, status: 'REJECTED', rejectedReason: null })).toContain('didn’t say why');
  });

  it('says nothing for a template that isn’t rejected', () => {
    expect(rejectionSentence(ORDER_READY)).toBeNull();
  });
});

describe('filters and sync time', () => {
  it('counts approved as ready, pending as in review, and keeps paused for All', () => {
    const paused = { ...ORDER_READY, status: 'PAUSED' };
    expect(matchesFilter(ORDER_READY, 'ready')).toBe(true);
    expect(matchesFilter({ ...ORDER_READY, status: 'PENDING' }, 'review')).toBe(true);
    expect(['all', 'ready', 'review', 'rejected'].map((filter) => matchesFilter(paused, filter as 'all'))).toEqual([true, false, false, false]);
  });

  it('takes the newest sync time', () => {
    expect(lastSyncedAt([ORDER_READY, { ...ORDER_READY, syncedAt: '2026-12-10T11:00:00Z' }, { ...ORDER_READY, syncedAt: '2026-12-09T11:00:00Z' }])).toBe('2026-12-10T11:00:00Z');
    expect(lastSyncedAt([])).toBeNull();
  });
});

describe('variables', () => {
  it('counts each variable once', () => {
    expect(variableCount('Hi {{1}}, {{1}}! Order {{2}}')).toBe(2);
    expect(variableCount('Welcome!')).toBe(0);
    expect(variableCount(null)).toBe(0);
  });

  it('fills each variable with its value', () => {
    expect(filledIn('Hi {{1}}, your order {{2}} is ready', ['Sam', '#2001'])).toBe('Hi Sam, your order #2001 is ready');
  });

  it('shows values given instead of a header’s example', () => {
    expect(headerParts({ format: 'TEXT', text: 'Order {{1}}', example: '#1042' }, ['#2001'])).toEqual([{ text: 'Order ', variable: false }, { text: '#2001', variable: true }]);
  });

  it('shows an empty value as written', () => {
    expect(previewParts('Hi {{1}}', [''])).toEqual([{ text: 'Hi ', variable: false }, { text: '{{1}}', variable: true }]);
  });
});

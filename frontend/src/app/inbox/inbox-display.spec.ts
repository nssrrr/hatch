import { avatarText, contactLabel, previewOf, timeAgo } from './inbox-display';
import { Conversation, InboxMessage } from './inbox.models';

const SENT_AT = '2026-12-06T10:00:00Z';
const SENT = Date.parse(SENT_AT);
const MINUTE = 60_000;

const TEXT: InboxMessage = { id: 'm1', direction: 'INCOMING', type: 'text', text: 'Hi!', sentAt: SENT_AT };
const NAMELESS: Conversation = { id: 'c1', contactWaId: '15550002222', contactName: null, phoneNumberId: '109876543210001', lastMessage: TEXT };

describe('timeAgo', () => {
  it('says just now within the first minute', () => {
    expect(timeAgo(SENT_AT, SENT + 59_000)).toBe('just now');
  });

  it('counts minutes within the first hour', () => {
    expect(timeAgo(SENT_AT, SENT + 5 * MINUTE)).toBe('5 min ago');
  });

  it('counts hours within the first day', () => {
    expect(timeAgo(SENT_AT, SENT + 3 * 60 * MINUTE)).toBe('3 h ago');
  });

  it('gives the date after a day', () => {
    expect(timeAgo(SENT_AT, SENT + 2 * 24 * 60 * MINUTE)).not.toContain('ago');
  });
});

describe('a contact without a profile name', () => {
  it('is shown by their number', () => {
    expect(contactLabel(NAMELESS)).toBe('+15550002222');
  });

  it('gets the last two digits of their number as an avatar', () => {
    expect(avatarText(NAMELESS)).toBe('22');
  });
});

describe('previewOf', () => {
  it('shows a text message as its text', () => {
    expect(previewOf(TEXT)).toBe('Hi!');
  });

  it('names a message type it has no label for', () => {
    expect(previewOf({ ...TEXT, type: 'reaction', text: null })).toBe('A reaction message');
  });
});

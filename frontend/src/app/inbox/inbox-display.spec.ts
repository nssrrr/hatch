import { avatarText, contactLabel, teamBannerOf, previewOf, replyTimeLeft, senderLabel, timeAgo } from './inbox-display';
import { Conversation, InboxMessage } from './inbox.models';

const SENT_AT = '2026-12-06T10:00:00Z';
const SENT = Date.parse(SENT_AT);
const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const WINDOW_CLOSES_AT = '2026-12-07T10:00:00Z';
const WINDOW_CLOSES = Date.parse(WINDOW_CLOSES_AT);

const TEXT: InboxMessage = { id: 'm1', direction: 'INCOMING', type: 'text', text: 'Hi!', sentAt: SENT_AT, status: null, failureReason: null, sender: null, sentByName: null, templateName: null, templateLanguage: null, choices: null };
const NAMELESS: Conversation = { id: 'c1', contactWaId: '15550002222', contactName: null, phoneNumberId: '109876543210001', replyWindowClosesAt: WINDOW_CLOSES_AT, lastMessage: TEXT, handledBy: 'BOT', handedOverBy: null, handoverNote: null, handedOverAt: null, takenOverBy: null, takenOverAt: null };
const HANDED_OVER: Conversation = { ...NAMELESS, contactName: 'Sam', handledBy: 'TEAM', handedOverBy: 'Help Bot', handoverNote: ' Wants a person ', handedOverAt: SENT_AT };

describe('replyTimeLeft', () => {
  it('counts whole hours, rounded down', () => {
    expect(replyTimeLeft(WINDOW_CLOSES_AT, WINDOW_CLOSES - 5.9 * HOUR)).toBe('5 hours');
  });

  it('says one hour without a plural', () => {
    expect(replyTimeLeft(WINDOW_CLOSES_AT, WINDOW_CLOSES - 90 * MINUTE)).toBe('1 hour');
  });

  it('counts minutes in the last hour', () => {
    expect(replyTimeLeft(WINDOW_CLOSES_AT, WINDOW_CLOSES - 40 * MINUTE)).toBe('40 minutes');
  });

  it('says less than a minute at the very end', () => {
    expect(replyTimeLeft(WINDOW_CLOSES_AT, WINDOW_CLOSES - 30_000)).toBe('less than a minute');
  });

  it('gives nothing once the window has closed', () => {
    expect(replyTimeLeft(WINDOW_CLOSES_AT, WINDOW_CLOSES)).toBeNull();
  });

  it('gives nothing when the customer never wrote', () => {
    expect(replyTimeLeft(null, SENT)).toBeNull();
  });
});

describe('teamBannerOf', () => {
  it('has nothing while bots have the chat', () => {
    expect(teamBannerOf(NAMELESS, SENT)).toBeNull();
  });

  it('names the bot, the customer and when, with the note trimmed', () => {
    expect(teamBannerOf(HANDED_OVER, SENT + 5 * MINUTE)).toEqual({ title: 'Help Bot handed Sam to your team · 5 min ago', note: 'Wants a person' });
  });

  it('names the agent who took the chat, and when', () => {
    expect(teamBannerOf({ ...NAMELESS, handledBy: 'TEAM', takenOverBy: 'Ahmad', takenOverAt: SENT_AT }, SENT + 2 * HOUR)).toEqual({ title: 'Ahmad took over this chat · 2 h ago', note: null });
  });

  it('says the team has the chat when no bot handed it over', () => {
    expect(teamBannerOf({ ...HANDED_OVER, handedOverBy: null, handoverNote: null }, SENT)).toEqual({ title: 'Your team has this chat', note: null });
  });
});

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

describe('senderLabel', () => {
  it('calls a bot\'s message "Bot"', () => {
    expect(senderLabel({ ...TEXT, direction: 'OUTGOING', status: 'SENT', sender: 'BOT' })).toBe('Bot');
  });

  it('names the agent who sent a reply', () => {
    expect(senderLabel({ ...TEXT, direction: 'OUTGOING', status: 'SENT', sender: 'AGENT', sentByName: 'Ahmad', templateName: null, templateLanguage: null, choices: null })).toBe('Ahmad');
  });

  it('has nothing for the customer\'s own message', () => {
    expect(senderLabel(TEXT)).toBeNull();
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

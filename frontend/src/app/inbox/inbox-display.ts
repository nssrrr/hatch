import { initialsOf } from '../auth/auth.models';
import { Conversation, InboxMessage } from './inbox.models';

const MINUTE_MS = 60_000;
const HOUR_MS = 60 * MINUTE_MS;
const DAY_MS = 24 * HOUR_MS;
const AVATAR_TONES = 4;

// Only text is supported so far (004). Everything else is named, so the agent knows what the customer sent.
const NON_TEXT_LABELS: Record<string, string> = {
  image: '📷 Photo',
  video: '🎬 Video',
  audio: '🎤 Voice message',
  document: '📄 Document',
  sticker: '💬 Sticker',
  location: '📍 Location',
  contacts: '👤 Contact card',
};

// WhatsApp IDs are the number without the "+"
export function contactNumber(conversation: Conversation): string {
  return `+${conversation.contactWaId}`;
}

export function contactLabel(conversation: Conversation): string {
  return conversation.contactName ?? contactNumber(conversation);
}

// Without a profile name, the last two digits of the number tell chats apart better than a "+"
export function avatarText(conversation: Conversation): string {
  if (conversation.contactName) return initialsOf(conversation.contactName);
  return conversation.contactWaId.slice(-2);
}

// The same contact always gets the same colour
export function avatarTone(waId: string): number {
  let sum = 0;
  for (const digit of waId) sum += digit.charCodeAt(0);
  return sum % AVATAR_TONES;
}

// Text: typed, a template's filled-in body, a bot's message with buttons, or a button the customer tapped (its title)
const TEXT_TYPES = new Set(['text', 'template', 'button', 'interactive']);

export function isSupported(message: InboxMessage): boolean {
  return TEXT_TYPES.has(message.type) && message.text !== null;
}

export function nonTextLabel(message: InboxMessage): string {
  return NON_TEXT_LABELS[message.type] ?? `A ${message.type} message`;
}

// Who an outgoing message is from, under the bubble: the agent's name, or "Bot". Null for the customer's own.
export function senderLabel(message: InboxMessage): string | null {
  if (message.sender === 'BOT') return 'Bot';
  return message.sentByName;
}

export function previewOf(message: InboxMessage): string {
  if (isSupported(message)) return message.text ?? '';
  return nonTextLabel(message);
}

// How long the agent can still reply freely: "5 hours", "1 minute", "less than a minute". Rounded down, so it never
// promises more time than there is. Null once WhatsApp's 24-hour window has closed.
export function replyTimeLeft(closesAt: string | null, now: number): string | null {
  if (!closesAt) return null;
  const left = Date.parse(closesAt) - now;
  if (left <= 0) return null;
  if (left >= HOUR_MS) return countOf(Math.floor(left / HOUR_MS), 'hour');
  if (left >= MINUTE_MS) return countOf(Math.floor(left / MINUTE_MS), 'minute');
  return 'less than a minute';
}

function countOf(count: number, unit: string): string {
  return count === 1 ? `1 ${unit}` : `${count} ${unit}s`;
}

// The banner of a chat the team has: which bot handed it over or which agent took it, and when
export interface TeamBanner {
  title: string;
  note: string | null;
}

export function teamBannerOf(conversation: Conversation, now: number): TeamBanner | null {
  if (conversation.handledBy !== 'TEAM') return null;
  if (conversation.takenOverBy && conversation.takenOverAt) return { title: `${conversation.takenOverBy} took over this chat · ${timeAgo(conversation.takenOverAt, now)}`, note: null };
  const note = conversation.handoverNote?.trim() || null;
  if (!conversation.handedOverBy || !conversation.handedOverAt) return { title: 'Your team has this chat', note };
  return { title: `${conversation.handedOverBy} handed ${contactLabel(conversation)} to your team · ${timeAgo(conversation.handedOverAt, now)}`, note };
}

// "just now", "5 min ago", "3 h ago", then the date
export function timeAgo(sentAt: string, now: number): string {
  const sent = new Date(sentAt);
  const elapsed = now - sent.getTime();
  if (elapsed < MINUTE_MS) return 'just now';
  if (elapsed < HOUR_MS) return `${Math.floor(elapsed / MINUTE_MS)} min ago`;
  if (elapsed < DAY_MS) return `${Math.floor(elapsed / HOUR_MS)} h ago`;
  return sent.toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
}

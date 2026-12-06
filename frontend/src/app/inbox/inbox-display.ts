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

export function contactLabel(conversation: Conversation): string {
  return conversation.contactName ?? `+${conversation.contactWaId}`;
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

export function isSupported(message: InboxMessage): boolean {
  return message.type === 'text' && message.text !== null;
}

export function nonTextLabel(message: InboxMessage): string {
  return NON_TEXT_LABELS[message.type] ?? `A ${message.type} message`;
}

export function previewOf(message: InboxMessage): string {
  if (isSupported(message)) return message.text ?? '';
  return nonTextLabel(message);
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

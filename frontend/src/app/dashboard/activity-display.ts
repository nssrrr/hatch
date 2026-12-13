import { ActivityItem, ActivityKind } from './activity.models';
import { badgeTitle } from './progress-display';

// A sentence as pieces, so names can be bold and a bot's name a link. Spaces live inside the text pieces.
// 'gone' is a bot that no longer exists, so it has no link.
export type SentencePart = { kind: 'text'; text: string } | { kind: 'strong'; text: string } | { kind: 'bot'; text: string; flowId: string } | { kind: 'gone'; text: string };

// live: a bot went live, a number connected or someone joined the team; off: a bot was turned off; milestone: something worth a small celebration
export type ActivityTone = 'live' | 'off' | 'milestone';

const NO_ACTOR = 'Someone';
const GONE_BOT = 'a bot that’s gone';
const NO_CONTACT = 'a customer';
const NO_BUSINESS = 'Your business';

const TONES: Record<ActivityKind, ActivityTone> = {
  FLOW_PUBLISHED: 'live',
  FLOW_TURNED_OFF: 'off',
  NUMBER_CONNECTED: 'live',
  FIRST_MESSAGE: 'milestone',
  MESSAGES_MILESTONE: 'milestone',
  RUNS_MILESTONE: 'milestone',
  BADGE_EARNED: 'milestone',
  MEMBER_JOINED: 'live',
};

const SENTENCES: Record<ActivityKind, (item: ActivityItem) => SentencePart[]> = {
  FLOW_PUBLISHED: (item) => [strong(actorOf(item)), text(' published '), botOf(item)],
  FLOW_TURNED_OFF: (item) => [strong(actorOf(item)), text(' turned off '), botOf(item)],
  NUMBER_CONNECTED: (item) => [strong(item.details.businessName ?? NO_BUSINESS), text('’s number '), strong(item.details.number ?? ''), text(' is connected')],
  FIRST_MESSAGE: (item) => [text('Your first customer message arrived, from '), strong(item.details.contactName ?? NO_CONTACT), text(' 🎉')],
  MESSAGES_MILESTONE: (item) => [text('Your customers have sent '), strong(`${item.details.count ?? 0} messages`), text(' 🎉')],
  RUNS_MILESTONE: (item) => [botOf(item), text(' has handled '), strong(`${item.details.count ?? 0} chats`), text(' 🎉')],
  BADGE_EARNED: (item) => [text('You earned the '), strong(badgeTitle(item.details.badge)), text(' badge 🏅')],
  MEMBER_JOINED: (item) => [strong(actorOf(item)), text(' joined the team 👋')],
};

export function sentenceOf(item: ActivityItem): SentencePart[] {
  return SENTENCES[item.kind](item);
}

export function toneOf(item: ActivityItem): ActivityTone {
  return TONES[item.kind];
}

// Only things a person did have someone to show; the rest get the bird
export function hasActor(item: ActivityItem): boolean {
  return item.actor !== null;
}

export function actorOf(item: ActivityItem): string {
  return item.actor?.name ?? NO_ACTOR;
}

function botOf(item: ActivityItem): SentencePart {
  const flow = item.flow;
  if (!flow?.name) return { kind: 'gone', text: GONE_BOT };
  return { kind: 'bot', text: flow.name, flowId: flow.id };
}

function text(value: string): SentencePart {
  return { kind: 'text', text: value };
}

function strong(value: string): SentencePart {
  return { kind: 'strong', text: value };
}

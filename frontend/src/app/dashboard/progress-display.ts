import { BadgeName, ChecklistStep, ChecklistStepName, Progress } from './activity.models';

export interface BadgeLabel {
  title: string;
  // How to earn it, shown while it's still to earn
  hint: string;
  glyph: string;
}

export interface BadgeTile extends BadgeLabel {
  badge: BadgeName;
  earned: boolean;
  // "Earned 12 Dec", or the hint while it's still to earn
  detail: string;
}

export interface ChecklistRow {
  step: ChecklistStepName;
  label: string;
  // Where to go to do it
  link: string;
  done: boolean;
}

const BADGES: Record<BadgeName, BadgeLabel> = {
  NUMBER_CONNECTED: { title: 'Connected', hint: 'Connect your WhatsApp Business number', glyph: '📱' },
  FIRST_BOT_LIVE: { title: 'First bot live', hint: 'Publish your first bot', glyph: '🐣' },
  FIRST_MESSAGE: { title: 'First hello', hint: 'Get a message from a customer', glyph: '👋' },
  FIRST_INBOX_REPLY: { title: 'First reply', hint: 'Reply to a customer from the inbox', glyph: '💬' },
  FIRST_TEMPLATE_SENT: { title: 'First template', hint: 'Send a template from the inbox', glyph: '📨' },
  FIRST_BOT_CHAT: { title: 'First bot chat', hint: 'Have a bot finish a chat', glyph: '🤖' },
  HUNDRED_MESSAGES: { title: '100 messages', hint: 'Get 100 messages from customers', glyph: '💯' },
};

const STEPS: Record<ChecklistStepName, { label: string; link: string }> = {
  NUMBER_CONNECTED: { label: 'Connect your number', link: '/settings' },
  FIRST_BOT_LIVE: { label: 'Hatch your first bot', link: '/flows' },
  FIRST_MESSAGE: { label: 'Get your first customer message', link: '/inbox' },
  FIRST_INBOX_REPLY: { label: 'Reply from the inbox', link: '/inbox' },
  FIRST_TEMPLATE_SENT: { label: 'Send a template', link: '/inbox' },
};

const UNKNOWN_BADGE = 'new';

export function badgeTitle(badge: BadgeName | undefined): string {
  if (!badge) return UNKNOWN_BADGE;
  return BADGES[badge].title;
}

export function badgeTilesOf(progress: Progress): BadgeTile[] {
  const tiles: BadgeTile[] = [];
  for (const { badge, earnedAt } of progress.badges) {
    const label = BADGES[badge];
    const detail = earnedAt ? `Earned ${dayOf(earnedAt)}` : label.hint;
    tiles.push({ ...label, badge, earned: earnedAt !== null, detail });
  }
  return tiles;
}

export function checklistRowsOf(steps: ChecklistStep[]): ChecklistRow[] {
  return steps.map(({ step, done }) => ({ step, done, ...STEPS[step] }));
}

// The checklist goes away once every step is done
export function isChecklistDone(progress: Progress): boolean {
  return progress.checklist.every((step) => step.done);
}

function dayOf(at: string): string {
  return new Date(at).toLocaleDateString(undefined, { day: 'numeric', month: 'short' });
}

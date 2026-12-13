// The dashboard's feed, as platform-service's GET /api/activity returns it: newest first, at most 50
export type ActivityKind = 'FLOW_PUBLISHED' | 'FLOW_TURNED_OFF' | 'NUMBER_CONNECTED' | 'FIRST_MESSAGE' | 'MESSAGES_MILESTONE' | 'RUNS_MILESTONE' | 'BADGE_EARNED' | 'MEMBER_JOINED';

// What an item says beyond its kind; each kind fills in only what it needs
export interface ActivityDetails {
  version?: number;
  // A connected WhatsApp number, as Meta shows it, and the business name it carries
  number?: string;
  businessName?: string;
  // The customer who sent the workspace's first message
  contactName?: string;
  // How many customer messages, or chats a bot finished, a milestone marks
  count?: number;
  // The badge a BADGE_EARNED item is about
  badge?: BadgeName;
}

export interface ActivityItem {
  id: string;
  kind: ActivityKind;
  occurredAt: string;
  // null when no one did it, like a milestone
  actor: { name: string } | null;
  // null when it isn't about a bot; name is null when the bot is gone
  flow: { id: string; name: string | null } | null;
  details: ActivityDetails;
}

// The quick numbers above the feed, from GET /api/activity/numbers: bots live now, and what happened since `since`
// (the last 7 days, today included)
export interface ActivityNumbers {
  liveFlows: number;
  messagesReceived: number;
  runsCompleted: number;
  since: string;
}

// The workspace's badges and getting-started checklist, from GET /api/progress (015)
export type BadgeName = 'NUMBER_CONNECTED' | 'FIRST_BOT_LIVE' | 'FIRST_MESSAGE' | 'FIRST_INBOX_REPLY' | 'FIRST_TEMPLATE_SENT' | 'FIRST_BOT_CHAT' | 'HUNDRED_MESSAGES';

// Each checklist step is ticked by the badge of the same name
export type ChecklistStepName = 'NUMBER_CONNECTED' | 'FIRST_BOT_LIVE' | 'FIRST_MESSAGE' | 'FIRST_INBOX_REPLY' | 'FIRST_TEMPLATE_SENT';

export interface ChecklistStep {
  step: ChecklistStepName;
  done: boolean;
}

export interface Progress {
  // Every badge, in the order to show them; earnedAt is null while it's still to earn
  badges: { badge: BadgeName; earnedAt: string | null }[];
  checklist: ChecklistStep[];
}

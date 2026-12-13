import { initialsOf } from '../auth/auth.models';
import { Invite, TeamMember } from './team.models';

const DAY_MS = 24 * 60 * 60 * 1000;

const ROLE_LABELS: Record<TeamMember['role'], string> = { OWNER: 'Owner', MEMBER: 'Member' };

// What the viewer can do to someone on the list: the owner removes members, a member leaves. Nobody removes the owner.
export type MemberAction = 'remove' | 'leave';

// A member as the Team card shows them
export interface MemberRow {
  userId: string;
  initials: string;
  name: string;
  email: string;
  roleLabel: string;
  isOwner: boolean;
  isYou: boolean;
  action: MemberAction | null;
}

// A pending invite as the Team card shows it. status is "Expires in 5 days", or "Expired".
export interface InviteRow {
  invite: Invite;
  initials: string;
  status: string;
}

export function memberRows(members: TeamMember[], myUserId: string | undefined, viewerIsOwner: boolean): MemberRow[] {
  return members.map((member) => memberRow(member, member.userId === myUserId, viewerIsOwner));
}

export function inviteRows(invites: Invite[], now: number = Date.now()): InviteRow[] {
  return invites.map((invite) => ({ invite, initials: invite.email.charAt(0).toUpperCase(), status: expiryOf(invite, now) }));
}

// The server says whether it's expired, so a wrong clock in the browser can't call a dead link alive. The rest counts
// calendar days to the expiry date, like the link's "until 20 Dec": rounding the time left up said 8 days for a new
// 7-day link whenever the server's clock was a moment ahead of the browser's.
export function expiryOf(invite: Invite, now: number = Date.now()): string {
  if (invite.expired) return 'Expired';
  const days = calendarDaysBetween(now, Date.parse(invite.expiresAt));
  if (days <= 0) return 'Expires today';
  if (days === 1) return 'Expires tomorrow';
  return `Expires in ${days} days`;
}

function memberRow(member: TeamMember, isYou: boolean, viewerIsOwner: boolean): MemberRow {
  const isOwner = member.role === 'OWNER';
  return { userId: member.userId, initials: initialsOf(member.name), name: member.name, email: member.email, roleLabel: ROLE_LABELS[member.role], isOwner, isYou, action: actionFor(isOwner, isYou, viewerIsOwner) };
}

function actionFor(isOwner: boolean, isYou: boolean, viewerIsOwner: boolean): MemberAction | null {
  if (isOwner) return null;
  if (isYou) return 'leave';
  return viewerIsOwner ? 'remove' : null;
}

// Rounded, since a day with a clock change has 23 or 25 hours
function calendarDaysBetween(from: number, to: number): number {
  return Math.round((startOfDay(to) - startOfDay(from)) / DAY_MS);
}

function startOfDay(time: number): number {
  const day = new Date(time);
  day.setHours(0, 0, 0, 0);
  return day.getTime();
}

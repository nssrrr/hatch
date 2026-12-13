import { expiryOf } from './team-display';
import { Invite } from './team.models';

// Times without a Z are the browser's local time, so the calendar days don't depend on where the tests run
const NOW = Date.parse('2026-12-13T16:45:00');
const INVITE: Invite = { id: 'invite-1', email: 'sam@hatch.test', invitedBy: 'Olive Owner', createdAt: '2026-12-13T16:45:00Z', expiresAt: '', expired: false };

describe('expiryOf', () => {
  it('says 7 days for a link made just now, even when the server’s clock is a moment ahead', () => {
    expect(expiryOf(expiringAt('2026-12-20T16:45:00.500'), NOW)).toBe('Expires in 7 days');
  });

  it('counts the days to the expiry date, like the link’s “until 20 Dec”', () => {
    expect(expiryOf(expiringAt('2026-12-20T09:00:00'), NOW)).toBe('Expires in 7 days');
  });

  it('says tomorrow for a link that stops working tomorrow', () => {
    expect(expiryOf(expiringAt('2026-12-14T08:00:00'), NOW)).toBe('Expires tomorrow');
  });

  it('says today for a link that stops working later today', () => {
    expect(expiryOf(expiringAt('2026-12-13T23:00:00'), NOW)).toBe('Expires today');
  });

  it('believes the server when it says the link has expired', () => {
    expect(expiryOf({ ...expiringAt('2026-12-20T16:45:00'), expired: true }, NOW)).toBe('Expired');
  });
});

function expiringAt(localTime: string): Invite {
  return { ...INVITE, expiresAt: new Date(Date.parse(localTime)).toISOString() };
}

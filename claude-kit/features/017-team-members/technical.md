# 017 Team members: technical

> **Status:** done · **Services:** platform-service, gateway, frontend · **Started:** 2026-12-13 · **Done:** 2026-12-13
> Business side: [product.md](product.md)

## Summary

Let a workspace's owner bring other people in. The owner creates an invite for an email address and gets a one-time link. The invitee signs in with that address, opens the link and becomes a `MEMBER` of the workspace. Settings gets a Team card with the members and the pending invites, plus revoke, remove and leave. platform-service gets a `workspace_invites` table and the team endpoints. The gateway gets one route. The frontend gets the Team card, a join page and a return to the page you asked for after sign-in. No email is sent, and there's no new service, dependency or event.

## Plan

### Approach

- **An invite is a link the owner shares, not an email.** `POST /api/workspaces/invites { email }` makes a random 32-byte token (base64url) and answers with the link `https://<host>/join#<token>`. Hatch has no email service (002 left invites out for that reason). A link needs none, and it works over whatever the business already uses.
- **The token is stored hashed** (SHA-256, a one-way fingerprint: the database can check a token it's shown, but a leaked row or backup can't be turned back into a working link). So the link is shown once, when it's made. After that the owner can only make a new link, which replaces the old one.
- **The token travels in the URL fragment** (the part after `#`, which browsers never send to a server), and the app posts it to the API in the request body. It never lands in Caddy's or the gateway's logs, in line with "secrets are never logged". That's why the lookup is a POST, though it only reads.
- **An invite works once, for 7 days, for its email address.** Accepting needs a signed-in user whose token email matches the invite's, case ignored. Keycloak doesn't verify email addresses on staging (`verifyEmail: false` in `hatch-realm.json`), so the link is the real secret: the email check stops a forwarded link from being used by someone else's account. One pending invite per address per workspace: inviting the same address again replaces it, and the old link stops working.
- **Accepting is idempotent** (doing it twice has the same effect as doing it once). Someone who is already a member just gets the workspace back. Either way the invite is deleted. The new `MEMBER` membership and the deletion happen in one transaction. Slice 2 adds a `MEMBER_JOINED` feed item to the same transaction.
- **Tenancy.** `workspace_invites` is customer data (the addresses a business invited), so it has a `workspace_id` marked `@TenantId`, and listing and revoking need no hand-written scoping. Lookup and accept can't know the workspace in advance: `findWorkspaceIdByTokenHashAcrossWorkspaces` (native, the named exception in decisions.md, 2026-12-05) finds it, and the rest runs in `WorkspaceScope.run(workspaceId, ...)`, which wins over the caller's own `X-Workspace-Id`. `workspace_members` stays global, as 002 decided, so the members list reads it with the workspace from the gateway-checked header, the same way `/internal/memberships` takes a workspace.
- **Roles.** Only the owner invites, revokes and removes. platform-service checks the caller's role itself, since it owns memberships (`WorkspaceMemberRepository.findRoleOf`), and answers 403 otherwise. A member can do everything else in the workspace, and can leave. The owner can't leave or be removed.
- **Back to the page you asked for after sign-in.** The gateway always sends people to `/` after Keycloak, so today a signed-out person opening a link would land on the dashboard. `signedInGuard` saves the URL it was asked for (fragment included) in `sessionStorage` before it sends the user to Keycloak, and goes there once they're back. This covers creating an account on Keycloak's Register page too, and fixes deep links such as `/flows/<id>` the same way.
- **Removing someone** deletes their membership. The gateway's cache lets them in for up to 60 more seconds (decisions.md, 2026-12-01, a known limit), and an open inbox socket only carries conversation IDs (2026-12-07), so nothing leaks in that minute.

Rejected:

- Sending the invite by email: needs a mail provider and SMTP settings, a new service to ask for. It can come later, sending the same link.
- Adding someone by email directly, with no link: they'd have to have signed in once already so platform-service knows them, and they'd never be asked.
- Keycloak groups or organizations for membership: tenancy stays out of Keycloak (decisions.md, 2026-12-01).
- Keeping the token so the link can be copied again later: one more secret at rest, for a small convenience.
- A standing "anyone with this link can join" workspace link: no say over who gets in.

### Assumptions

- No email sending: the owner copies the link and sends it themselves.
- Members can do everything except manage the team. Locking down other actions (the webhook secret's Rotate first) is a follow-up.
- Invites last 7 days.
- Invited people keep getting their own personal workspace on first sign-in. `/api/me` doesn't change.
- A workspace has exactly one owner, its creator. No promoting or handing over.

### Changes per service

| Service | Change |
|---|---|
| platform-service | `V11__workspace_invites.sql`. A `team/` package: `Invite` (entity, `@TenantId`), `InviteRepository` (with `findWorkspaceIdByTokenHashAcrossWorkspaces`), `InviteService` (create, look up, accept, revoke), `TeamService` (members, remove, leave), `TeamController` (`/api/workspaces/...`), `InviteController` (`/api/invites/...`), DTO records. `MEMBER_JOINED` as a new activity kind (slice 2). |
| gateway | `/api/invites/**` to platform-service in `application.yml`. No filter change: those calls carry the user's current workspace header, which passes the check as usual, and platform-service ignores it there. |
| frontend | `team/`: `TeamService`, `team.models.ts`, `TeamCard` (shown in Settings), `JoinPage` (route `join`, under `signedInGuard`). The guard's return-to. `WorkspaceService.select` after joining and leaving. The feed's sentence for `MEMBER_JOINED` (slice 2). |

### Data

platform-service `V11__workspace_invites.sql`:

```sql
CREATE TABLE workspace_invites (
    id UUID PRIMARY KEY,
    workspace_id UUID NOT NULL REFERENCES workspaces (id),
    email VARCHAR(320) NOT NULL,
    token_hash CHAR(64) NOT NULL UNIQUE,
    invited_by UUID NOT NULL REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    UNIQUE (workspace_id, email)
);
```

- `email` is stored lower-cased. `token_hash` is the hex SHA-256 of the link's token.
- An invite is deleted when it's accepted or revoked. The feed keeps the history. An expired invite stays, shown as expired, until it's replaced or revoked.
- `workspace_members` doesn't change: its role check already allows `MEMBER`.

### Events and APIs

No new events.

REST, all in platform-service:

| Call | Answer | Who | Slice |
|---|---|---|---|
| `POST /api/workspaces/invites` `{ email }` | 201 `{ invite: { id, email, invitedBy, createdAt, expiresAt }, link }`. 400 for a bad address, 409 if that address is already a member. | owner | 1 |
| `POST /api/invites/lookup` `{ token }` | 200 `{ workspaceName, invitedBy, email, expiresAt }`. 404 unknown, 410 expired. | any signed-in user | 1 |
| `POST /api/invites/accept` `{ token }` | 200 `{ workspaceId, workspaceName }`. 404 unknown, 410 expired, 403 when the signed-in email isn't the invite's. | any signed-in user | 1 |
| `GET /api/workspaces/members` | 200 `[{ userId, name, email, role, joinedAt }]`, the owner first, then by join date | member | 2 |
| `GET /api/workspaces/invites` | 200 `[{ id, email, invitedBy, createdAt, expiresAt, expired }]`, newest first | member | 2 |
| `DELETE /api/workspaces/invites/{id}` | 204. 404 for another workspace's invite. | owner | 2 |
| `DELETE /api/workspaces/members/{userId}` | 204. The owner removes anyone but themselves, a member removes only themselves (leave). 403 otherwise, 409 for the owner. | owner, or the member themselves | 3 |

`MEMBER_JOINED` feed item (slice 2): the actor is the new member, the dedupe key `joined:<inviteId>`, so someone who leaves and is invited again gets a second item.

### Slices

Each slice runs end to end and can be shown to someone.

1. [x] **Invite and join.** **Done 2026-12-13**, checked on staging (see Testing). `V11` and the `Invite` entity. Create (owner only), lookup and accept. The gateway route. In Settings, a Team card with only the invite form and the new link with Copy. The `join` page: the bird, "Ahmad invited you to join Bakery Bros", Join, plus the states for expired, not valid, and signed in with another address. The guard's return-to. After Join, switch to the workspace and open the dashboard. Check on staging: a second Keycloak account, signed out, opens the link, registers, joins and sees my bots and chats.
2. [x] **The team list.** **Done 2026-12-13**, checked on staging; the feed item and a member's view were seen during slice 3's check (see Testing). The Team card lists members (initials, name, email, an Owner or Member pill, "You") and pending invites ("Expires in 5 days" or Expired, New link, Revoke). Members see the list without the buttons. "Sara joined the team" in the activity feed.
3. [x] **Remove and leave.** **Done 2026-12-13**, checked on staging (see Testing). Remove for the owner, after a confirm. Leave for a member, which then switches them to their own workspace. Check on staging: a removed member is refused within a minute.

### Risks

- A new user's trip through Keycloak's Register page has to come back to the same tab, or `sessionStorage` is gone. It does while `verifyEmail` is off. Turning email verification on would send them through their inbox, likely into another tab. (018 turned it on and moved the return-to to `localStorage`, kept for a day, for this reason: 018's slice 3.)
- A removed member's open page keeps the workspace selected and gets 403s until a reload, when `selectRememberedOrPersonal` drops it. Fine for now. A follow-up if it gets in the way.
- Members can rotate the webhook signing secret, connect numbers and publish bots. decisions.md (2026-12-12) says Rotate should be owner-only once roles exist, which needs the role in flow-engine (a header from the gateway, say). A follow-up, not part of this feature.
- Every invitee also has an empty personal workspace, so the switcher shows two. We switch them to the joined one on Join.

## Implementation notes

### Slice 1: invite and join (2026-12-13)

- **platform-service, `team/`:**
  - `V11__workspace_invites.sql` as planned, except `token_hash` is `VARCHAR(64)`, not `CHAR(64)`: Hibernate's `ddl-auto: validate` expects `varchar` for a `String`, and `bpchar` would fail startup.
  - `Invite` (`@TenantId`): `forEmail(email)` then `issueLink(tokenHash, invitedBy, now)`, which also serves a re-invite (same row, new hash and dates). `isExpired`, `isFor` (case ignored). `VALID_FOR` is 7 days.
  - `InviteToken`: `generate()` (32 bytes from `SecureRandom`, base64url) and `hashOf(token)` (hex SHA-256; a null token hashes like an empty one and matches nothing).
  - `InviteRepository`: `findByEmail`, `findByTokenHash`, and the native `findWorkspaceIdByTokenHashAcrossWorkspaces`.
  - `InviteService`: `create` is a normal `@Transactional` in the caller's workspace. `lookup` and `accept` find the workspace with the native query, then run a `TransactionTemplate` inside `WorkspaceScope.call(workspaceId, ...)`, a new variant of `run` that returns a value (`tenancy/WorkspaceScope`). The invite is read again inside the scope, since it may have been used or replaced in between.
  - `TeamController` (`POST /api/workspaces/invites`, workspace from `X-Workspace-Id`) and `InviteController` (`POST /api/invites/lookup`, `/accept`; the email comes from the token's `email` claim).
  - Errors in the one `ApiExceptionHandler`, each with a sentence the app shows: `InviteNotFoundException` 404, `InviteExpiredException` 410, `InviteForSomeoneElseException` 403, `AlreadyOnTeamException` 409, `InvalidInviteException` 400, `NotWorkspaceOwnerException` 403. The token is never in a message or log line.
- **platform-service, `workspace/`:** `WorkspaceMember.member(...)`, `WorkspaceMemberRepository.hasMemberWithEmail`, `MembershipService.requireOwner` (throws `NotWorkspaceOwnerException`, which later slices reuse for revoke and remove).
- **Differs from the plan:** `POST /api/workspaces/invites` answers `{ invite, token }`, not `{ invite, link }`. platform-service doesn't know the public host; the app builds the link (`inviteLink(token)` in `team.service.ts`, `<origin>/join#<token>`).
- **gateway:** `/api/invites/**` added to the `platform-api` route. No filter change.
- **frontend:**
  - `auth/signed-in.guard.ts`: before sending a signed-out visitor to Keycloak it keeps `state.url` (fragment included) in `sessionStorage` (`RETURN_TO_KEY`); once signed in, the next guard run sends them there, once. Deep links like `/flows/<id>` now survive sign-in too. **Changed by 018:** the page is now kept in `localStorage` (`hatch-saved-page`) for a day, since confirming an email opens a new tab, which is the Risks' trip; `/` and `/dashboard` are never saved.
- **Differs from the plan since 018:** Keycloak now confirms email addresses (`verifyEmail` on), and accepting an invite also needs a confirmed one (`email_verified`). The email match stays: it's what keeps a forwarded link from working for someone else.
  - `AuthService.refreshUser()`: reloads `/api/me` after joining, so the workspace menu lists the new workspace.
  - `team/`: `TeamService` (`invite`, `lookup`, `accept`), `team.models.ts`, `TeamCard` (Settings, between WhatsApp numbers and the webhook secret: the invite form for the owner, then the link once with Copy; members get "Only the workspace's owner can invite people."), `JoinPage` (route `join` under the guard; reads the token from `ActivatedRoute.snapshot.fragment`; loading, the invite with Join, the wrong-account state with Sign out, and the problem state with the cracked bird).
  - The Settings form field styles (`.field`, `.field-label`, `.field-input`, `.field-hint`) moved from `settings-page.scss` into `_settings-panel.scss`, so `TeamCard` can `@use` them.
  - The link wraps (`overflow-wrap: anywhere`) instead of scrolling sideways: on staging the first version showed a scrollbar inside the yolk box, and the link should stay readable and selectable in case the browser won't copy it.

### Slice 2: the team list (2026-12-13)

- **platform-service:**
  - `workspace/TeamMember` (record) and `WorkspaceMemberRepository.findTeamOf(workspaceId)`: one JPQL constructor query joining users, the owner first, then by `joined_at`. Memberships aren't tenant-scoped, so `TeamService.members` takes the workspace from the gateway-checked header, like `requireOwner`.
  - `team/InviteRow` and `InviteRepository.findNewestFirst()`: invites with the inviter's name joined in, filtered by `@TenantId`. `InviteDto` gained `expired`, worked out on the server, so a wrong clock in the browser can't call a dead link alive.
  - `InviteService.pending()` and `revoke(...)` (owner only; another workspace's invite is hidden by the tenant filter, so 404, the same as one already used). `InviteNotFoundException(inviteId)` names the ID for revoke; the token one still never carries the token.
  - `TeamController`: `GET /members`, `GET /invites`, `DELETE /invites/{id}` (204). The gateway route already covered `/api/workspaces/**`.
  - `MEMBER_JOINED` activity kind (`ActivityService.memberJoined`, `MANDATORY`, `ActivityDetails.none()`), recorded in `InviteService.addToTeam` only when the membership is new, inside the accept's transaction. Dedupe key `joined:<inviteId>`. `kind` is a plain `VARCHAR(40)`, so no migration.
- **frontend:**
  - `TeamService.members()` and `invites()` are `httpResource`s with the workspace in the request, so switching workspace reloads them (as `WebhookSecretService` does), plus `revoke(id)`.
  - `TeamCard` now lists members (initials, name, "You", email, an Owner or Member pill) and, under "Invited", pending invites ("Invited by Olive · Expires in 5 days", "Expired" in ember) with New link and Revoke for the owner. Members see both lists without buttons. After a new link or a revoke the invites list reloads; a revoke that gets a 404 counts as done (used or revoked in another tab), and revoking the invite whose link is on screen hides the link.
  - The row text and expiry are plain functions in `team-display.ts` (`memberRows`, `inviteRows`, `expiryOf`), like `activity-display.ts`. The new-link box moved out of `TeamCard` into `InviteReady`, which owns Copy, so the card stays one job.
  - The feed's sentence: "**Sam Teammate** joined the team 👋", with the joiner's initials and the `live` tone.

### Slice 3: remove and leave (2026-12-13)

- **platform-service:**
  - `TeamService.remove(workspaceId, keycloakId, userId)`: removing someone else needs the owner (`requireOwner`, 403); your own ID is leaving. Then the membership must exist (`NotOnTeamException`, 404) and not be the owner's (`OwnerStaysException`, 409, since there's no handing over). The order means a member asking to remove someone else gets 403 whether or not that person is on the team.
  - `DELETE /api/workspaces/members/{userId}` (204) on `TeamController`; `WorkspaceMember.isOwner()`. No feed item for leaving or removal: the plan only has the join, and a removal isn't news to celebrate.
  - Someone who leaves and is invited back gets a new invite row, so a second `joined:<inviteId>` feed item (tested).
- **frontend:**
  - Each member row is now `TeamMemberItem` (`li[hatch-team-member]`), with Remove (the owner, on everyone but themselves) or Leave (a member, on their own row) behind an inline confirm in ember: "Remove Sam from the team? They lose access to this workspace within a minute." (the gateway's 60-second membership cache, decisions.md 2026-12-01) or "Leave this workspace? You'll need a new invite to come back.", with Cancel or Stay. The row emits `confirmed`; `TeamCard.takeOff` does the request.
  - What each viewer may do is worked out in `team-display.ts` (`MemberRow.action`: `remove`, `leave` or none), so the template only shows what it's given.
  - After leaving, the card reloads `/api/me`, lets `WorkspaceService.selectRememberedOrPersonal` fall back to the personal workspace (the left one is gone from the list), and opens the dashboard. After removing, it reloads the members. A 404 on either counts as done, like revoke (`unlessGone`).
  - The row styles shared by member and invite rows moved to `team/_team-rows.scss` (a `row` mixin and the avatar and text classes).

### Close-out (2026-12-13)

From the principles review:

- An invite's row is its own component too, `TeamInviteItem` (`li[hatch-team-invite]`, inputs `row`, `canManage`, `busy`, outputs `newLink` and `revoke`), the twin of `TeamMemberItem`, so `TeamCard` only does the requests and holds the state.
- `InviteReady` says so when the browser won't copy the link ("Select the link and copy it yourself"), instead of doing nothing.
- Names: the Java projection `InviteRow` is now `InviteWithInviterName`, since `InviteRow` in the app is a display row; `MemberRow.role` is `roleLabel` ("Owner"), not to be confused with `TeamMember.role` (`OWNER`); `InviteApiTests` is `TeamApiTests`, since half of it tests the team.
- `InviteService.create` takes one `now` for the link's dates and the answer's `expired`.

## Problems faced

### 2026-12-13: A list assertion in MockMvc said `null` when the list was right

**Problem:** the new tests for the members and invites lists failed with `JSON path "$[*].name" expected:<[Olive Owner, Sam Teammate, Max Later]> but was:<null>`, though the endpoint answered the right list.
**Why:** Spring's `jsonPath(...).value(expected)` converts the JSON value to the expected value's class when the two differ. `List.of(...)` is a JDK-internal immutable class, which the JSON library can't build, so the converted value came back `null`.
**What we did:** assert lists with Hamcrest's `contains(...)` (`jsonPath("$[*].name", contains(...))`), as `FlowApiTests` already does. Lesson: in MockMvc, compare JSON arrays with a matcher, not `value(List.of(...))`.

### 2026-12-13: The leave test checked the workspace before the app had switched it

**Problem:** the spec for leaving answered the `DELETE` and the `/api/me` reload, awaited `fixture.whenStable()`, and still found the old workspace selected.
**Why:** leaving is an `async` method that awaits the reload, then switches workspace, then navigates. `whenStable()` only waits for work Angular tracks (pending HTTP, rendering), not for our own promise chain, so it returned before the switch.
**What we did:** the test waits for the outcome instead, `await vi.waitFor(() => expect(router.url).toBe('/dashboard'))`, then checks the workspace. The click helper also awaits `whenStable()`, since in a zoneless app nothing re-renders between a click and the next query until something waits.

## Bugs fixed

### 2026-12-13: A new 7-day invite said "Expires in 8 days"

**Symptom:** on staging, an invite made a moment earlier was listed as "Expires in 8 days", while its link box said "until 20 Dec", 7 days away.
**Cause:** `expiryOf` rounded the time left up (`Math.ceil` of milliseconds over a day). A new invite has exactly 7 days left by the server's clock, so if the browser's clock was even a second behind, that was 7 days and a bit, rounded up to 8.
**Fix:** count calendar days from today to the expiry date instead (`calendarDaysBetween`, rounded for 23- and 25-hour days), with "Expires today" and "Expires tomorrow" for 0 and 1. Small clock differences no longer matter, and the list agrees with the link box's date.
**Test:** `team-display.spec.ts`, "says 7 days for a link made just now, even when the server's clock is a moment ahead" (failed with "Expires in 8 days" before the fix), plus today, tomorrow and expired.

### 2026-12-13: New link wiped the address typed into the invite form

**Symptom:** found by the principles review at close-out, not by a user. With an address typed into "Invite someone", pressing New link on an existing invite emptied the field.
**Cause:** the form's invite and New link shared one success handler, `issued()`, which always cleared the form.
**Fix:** only the form's own invite clears it (`invitedFromForm`); New link leaves it alone.
**Test:** `team-card.spec.ts`, "keeps an address typed into the form when a new link is made for another invite" (failed with an empty field before the fix).

## Testing

Slice 1, run locally on 2026-12-13 (Docker Desktop for Testcontainers):

- platform-service `team/TeamApiTests` (14, Testcontainers, through MockMvc with a JWT and the workspace header, everyone signed in through `/api/me` first): the owner gets a token for a lower-cased address; only a 64-character hash is stored, never the token; a member can't invite (403); an address already on the team is refused (409); a non-address is refused (400); the preview names the inviter and the workspace; joining makes a `MEMBER` even though the request carries the joiner's own workspace header; the address matches whatever its case; an invite works once; someone else's account is refused (403) and joins nothing; an expired invite gives 410 for lookup and accept; a new link kills the old one; a made-up token finds nothing; someone already on the team just gets the workspace back.
- gateway `GatewayRoutesTests`: `/api/invites/accept` goes to platform-service.
- `./mvnw -pl platform-service,gateway -am verify`: platform-service 171 tests, gateway 23, all green.
- frontend (298 in all, green): `auth.spec` (the guard keeps the page, fragment included, and goes back to it once after sign-in), `team-card.spec` (4: invite and show the link, show the server's reason, Invite disabled while empty, a member sees no form), `join-page.spec` (5: reads the token after the #, joins and switches workspace and opens the dashboard, shows why an invite can't be used, the wrong-account state has no Join, a link without a token asks nothing), and `/join` is guarded (`app.routes.spec`).
- `npx ng build`: the join page is its own 4 kB chunk.

Checked on staging, 2026-12-13, signed in as the owner in Chrome:

- Flyway applied `11 workspace invites`, and the table matches the plan.
- Opening `/settings` signed out went to Keycloak; after signing in, the app came back to `/settings`, not the dashboard (the guard's return-to).
- The Team card made an invite for a made-up `example.com` address and showed the link, valid until 20 Dec. The table holds the address and a 64-character hash.
- Opening the link as the owner showed "Ahmad Nasser invited you to join Ahmad's workspace" with the wrong-account message and Sign out, no Join: the lookup works through the gateway, fragment and all.
- Inviting the same address again gave a new link, and the first one then showed "This invite can't be used" with the reason.
- No service's log on the server (Caddy, gateway, platform-service and the rest, last 30 minutes) contains the token.
- Joining, checked by Ahmad: a second Keycloak account, signed out in a private window, opened the link, registered, came back to the join page, joined, and saw the workspace's bots and chats.

Slice 2, run locally on 2026-12-13:

- platform-service `TeamApiTests` (22 now, 8 new): any member sees the team with the owner first, then by join date; pending invites newest first, with the inviter's name and `expired: false`; an expired invite stays listed as expired; a used invite leaves the list; a revoked link stops working (404) and leaves the list; a member can't revoke (403); another workspace's invite gives 404 and stays put; joining puts a `MEMBER_JOINED` item with the joiner's name at the top of the feed.
- `./mvnw -pl platform-service -am verify`: 179 tests, all green.
- frontend (311 in all, green): `team-card.spec` (11: invite and show the link with the list reloaded, the server's reason, Invite disabled while empty, the team with Owner, Member and "You", days left, expired, revoke reloads the list, a 404 on revoke counts as done, New link shows the new link, a member sees the lists without buttons, a failed load says so); `team-display.spec` (5, the expiry wording, see Bugs fixed); the feed's "joined the team" sentence (`dashboard-page.spec`); `settings-page.spec` now answers the card's two requests.
- `npx ng build`: the first download is unchanged at 317 kB.

Checked on staging, 2026-12-13, as the owner in Chrome:

- The Team card lists Ahmad (Owner, "You") and the second account from slice 1's check (Member), and the test invite under Invited with New link and Revoke.
- Revoke took the test invite off the list, and the row was gone from `workspace_invites`.
- Found two things and fixed them the same day: the lists were indented by the browser's default list padding (now reset, as Settings' other lists do), and a new invite said "Expires in 8 days" (Bugs fixed). After the redeploy the rows sit flush and a new invite says "Expires in 7 days".
- Not checked on staging: the "joined the team" feed item (the only join so far happened before this deploy, so there's no item) and a member's view of the card. Both are covered by the tests above; slice 3's leave-and-rejoin check on staging will produce a join and show both.

Slice 3, run locally on 2026-12-13:

- platform-service `TeamApiTests` (28 now, 6 new): the owner removes a member, who then has only their own workspace; a member can leave; a member can't remove someone else (403); the owner can't leave or be removed (409, with the reason); removing someone not on the team gives 404; someone who leaves and is invited back is on the feed twice.
- `./mvnw -pl platform-service -am verify`: 185 tests, all green.
- frontend (315 in all, green): `team-card.spec` (15 now, 4 new): the owner removes a member after the confirm and the list reloads; Cancel removes nobody; the owner's own row has no button; a member sees only Leave, and leaving switches to their own workspace and opens the dashboard.
- `npx ng build`: the first download is 317 kB, unchanged.

Checked on staging, 2026-12-13, as the owner in Chrome: the second account's row has Remove and the owner's row has none; Remove opens the ember confirm ("Remove Ahmad Nasser from the team? They lose access to this workspace within a minute.", Yes, remove and Cancel); Cancel closes it and removes nobody. The second account was left on the team.

Checked on staging after 018's deploy, 2026-12-13, as the owner in Chrome:

- The feed item from slice 2: the dashboard shows "Tester Testy joined the team 👋" and "test1 test2 joined the team 👋", one per join since slice 2 landed (two `MEMBER_JOINED` rows).
- The Team card lists the owner and three members, each with Remove.
- Checked by Ahmad, signed in as `test@hatch.com` in a private window (Claude can't type a member's password): the member's card shows the lists with Leave on their own row and no Remove or Invite; Leave, then "Yes, leave", landed on their own dashboard; a new invite from the owner let them rejoin; removed by the owner, their next request to the workspace was refused within a minute, and a reload put them back in their own workspace. (Since 018 a member needs a confirmed email to join; `test@hatch.com` had one.)
- The data agrees: a third `MEMBER_JOINED` item at 18:11 for the rejoin, and afterwards `test@hatch.com` is only in their own workspace, while the owner's team is the owner and two members.

Close-out, 2026-12-13:

- Principles review (`principles-reviewer`) over 017's files: 9 findings, all fixed (Implementation notes, Close-out), plus the New link bug it noticed (Bugs fixed). Also from it: the 4-step `andExpect` chains in `TeamApiTests` are `andExpectAll`, and invites made only to set up a test no longer pretend to use their token. Not acted on, as optional: moving `inviteLink` into `team-display.ts`, and one shared user lookup for `TeamService` and `InviteService`. Its notes on nested `@if` in templates are the project-wide pattern.
- After the fixes: `./mvnw -pl platform-service,gateway -am verify`: platform-service 188 (`TeamApiTests` 31), gateway 23, all green. Frontend 320 green (2 new in `team-card.spec`: the copy failure, and the New link bug). `npx ng build`: first download 317 kB. (`clean` fails while `services/target/sock` is in use; the stale `InviteApiTests` and `InviteRow` classes were deleted from `target/` by hand instead.)
- Redeployed; on staging the Team card lists the owner and two members with "Owner" and "Member". No invite was pending, so `TeamInviteItem` was seen only in tests.
- Only checked by hand: everything that needs two people signed in (joining, leaving, removing, refusal within a minute).

## Decisions

- [2026-12-13: Team members join through a link the owner shares, not an email](../../decisions.md)
- [2026-12-13: Invite tokens are stored hashed and travel after the #](../../decisions.md)

## Follow-ups

- **Invites by email.** 018 gave Hatch a way to send email (Keycloak over SMTP, caught by Mailpit for now), so the same link could also be emailed. That needs Hatch itself to send mail, not only Keycloak: a feature of its own.
- **What a member may do.** Members can still rotate the webhook signing secret, connect numbers and publish bots. decisions.md (2026-12-12) says Rotate goes owner-only once roles exist; flow-engine needs the role for that (a header from the gateway, say).
- **A removed member's open page** keeps the workspace selected and shows errors until a reload. Catching a 403 on the workspace and switching them to their own would be friendlier.
- **Handing a workspace over**, a second owner, and renaming a workspace ("Ahmad's workspace" stays the shared name).
- **The personal workspace every invitee gets** sits empty in their switcher.
- **Sign out from the join page loses the invite** (wrong account, or 018's unconfirmed email): they have to open the link again. Saving the page before signing out would bring them straight back.

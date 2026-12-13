# 017 Team members

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

A business rarely has one person on WhatsApp. The owner sets Hatch up, but support agents answer the chats and someone in marketing builds the bots. Today everyone who signs up gets their own empty workspace, and there's no way to bring a colleague into yours. The only way to work as a team is to share one login: nobody knows who replied to a customer, and when someone leaves the company there's no way to take their access away without changing the password for everyone.

## Who it's for

- The business owner, who brings the team in and decides who stays.
- Support agents and marketers, who join the owner's workspace to answer chats and build bots.

## What it does

The owner invites a colleague by email address and gets a private invite link to send them, on WhatsApp, Slack or wherever the team already talks. The colleague opens the link, signs in or creates an account, and joins with one click. From then on they see the same bots, chats and templates as the owner, and their replies carry their own name. Settings shows everyone on the team and the invites still waiting. The owner can cancel an invite or remove someone, and a team member can leave.

## User stories

- As a business owner, I want to invite my support agent, so they can answer customers from the shared inbox under their own name.
- As a support agent, I want to join my company's workspace from a link, so nobody has to set me up.
- As a business owner, I want to see who's on my team and remove someone who has left the company, so former staff can't read customer chats.
- As a business owner, I want to cancel an invite I sent to the wrong address.
- As a team member, I want to leave a workspace I no longer work in.

## How it works for the user

1. The owner opens Settings, finds the Team card, types a colleague's email address and presses Invite.
2. Hatch shows a private link, valid for 7 days, with a Copy button. The owner sends it to the colleague however they like.
3. The colleague opens the link. If they aren't signed in, they sign in or create an account (confirming their email address, since 018), and come straight back to the invite.
4. They see "Ahmad invited you to join Bakery Bros", with the bird, and press Join. If they're signed in with a different address, the page says so and offers Sign out instead.
5. They land on the workspace's dashboard. The activity feed says "Sara joined the team 👋".
6. From then on, the Team card lists everyone with their role, and the invites still waiting ("Expires in 5 days", or Expired). The owner can make a fresh link, which stops the old one, or revoke an invite.
7. The owner can remove a member, after a confirm: "Remove Sara from the team? They lose access to this workspace within a minute." A member sees Leave on their own row instead ("You'll need a new invite to come back"), and lands back in their own workspace. The owner can't leave or be removed.

## Business value

- Hatch becomes something a team can use, which is how it's meant to be sold: one business, one workspace, many team members.
- Every reply in the inbox shows who sent it, so the business knows who said what to which customer.
- When someone leaves, the owner removes them in one click. Nobody else's login changes.
- The invite only works for the address it was sent to, so a forwarded link doesn't let a stranger in.
- For Hatch: more people per workspace means more daily use, and a natural basis for per-seat pricing later.

## The fun part

- The invite page greets the colleague with the bird: a small welcome, not a form.
- "Sara joined the team" shows up in the activity feed, alongside the bots' milestones.
- That's all. No badge for inviting people: gamification stays at badges and the checklist.

## How we'll know it works

- A colleague can go from opening the link to seeing the workspace's chats in under a minute, account creation included.
- Someone removed from a team can't open that workspace's chats a minute later.
- To measure later: the share of workspaces with more than one member, and the time from invite to join.

## Out of scope

- Sending the invite by email. Hatch itself sends no email yet (since 018 the sign-in service sends its own, to confirm addresses), so the owner shares the link.
- Roles beyond owner and member, a second owner, or handing a workspace over to someone else.
- Limiting what a member can do. For now a member can do everything except manage the team.
- Renaming a workspace. A shared workspace keeps its first name, such as "Ahmad's workspace".
- Skipping the personal workspace. An invited colleague still gets their own empty workspace when they first sign up, next to the one they joined.

## Demo

Two minutes on staging: the owner in a normal window, a colleague in a private one. Use a colleague account that has already confirmed its email (or make one, as in 018's demo).

1. **Invite.** As the owner, open Settings → Team, type the colleague's address and press Invite. Point out the link box: valid for 7 days, shown once, with Copy. The invite appears under "Invited".
2. **Join.** Paste the link into the private window and sign in as the colleague. The bird says "… invited you to join …". Press Join: they land on the shared dashboard and can open the same bots and chats.
3. **The feed.** Back in the owner's window, the dashboard says "… joined the team 👋". In Settings → Team, the colleague is listed as Member.
4. **Leave or remove.** In the private window, the colleague's own row has Leave; the owner sees Remove on it. Remove them, confirm, and within a minute the colleague's workspace stops answering; a reload puts them back in their own.
5. **The point to make:** no shared passwords. Each person has their own login, replies under their own name, and loses access the moment they're taken off the team. The link only works for the address it was made for.

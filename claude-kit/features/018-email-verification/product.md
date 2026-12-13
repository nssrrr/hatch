# 018 Email verification

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

Anyone can create a Hatch account with any email address today, including one that isn't theirs, and Hatch never checks. That matters more now that teams exist: an invite is meant for one person's address, and the owner trusts that whoever joins really owns it. A typo at sign-up also goes unnoticed, so the person can't be reached at that address later.

## Who it's for

- Everyone who creates a Hatch account.
- Business owners who invite colleagues and need to know the right person joined.

## What it does

When someone creates an account, Hatch emails them a confirmation link. Once they click it, they're in. Until then, the sign-in page tells them where the email went and lets them send it again.

## User stories

- As a new user, I want to confirm my email address in one click, so I can get on with building my first bot.
- As a business owner, I want only the real owner of an email address to join through my invite, so a forwarded link can't let a stranger into my chats.
- As a new user who can't find the email, I want to send it again from the sign-in page.

## How it works for the user

1. They create an account on Hatch's sign-up page.
2. Hatch shows "Check your inbox": "We sent a link to (their address). Click it to confirm your email address, and you're in." If nothing arrives, it suggests the spam folder and lets them send it again.
3. They open "Confirm your email for Hatch" and click "Confirm my email address". The link works for a day.
4. They're signed in and land in Hatch. If they started from a team invite, they land back on the invite, ready to join, even though the link opened a new tab.
5. People who signed up before this was switched on are asked to confirm once, the next time they sign in.
6. Someone who opens the link in a browser that's signed in to another Hatch account is told to sign out first. Someone still signed in from before confirming can't join a team until they've confirmed: the invite tells them to sign out and back in.

## Business value

- **For the customer:** the people on their team are who they say they are. Anything Hatch sends later (invites, password resets, alerts) reaches a real, working address.
- **For Hatch:** every account has a reachable address, which onboarding and re-engagement emails will need. Fewer throwaway sign-ups. It's a step every serious business tool has, so its absence would stand out to the businesses we want to win.

## The fun part

The "Check your inbox" page keeps the bird and Hatch's voice, so the extra step feels like part of hatching your first bot rather than a gate. Nothing more than that: it's a step to get through quickly.

## How we'll know it works

- No account can open Hatch without a confirmed address.
- Most people confirm within a few minutes of signing up. Good looks like nearly all confirmed sign-ups doing it within the hour.
- Few people ask for the email again. Many re-sends would mean the email is slow or landing in spam.

## Out of scope

- Real delivery on the staging server: there, emails land in a test mailbox the team opens in the browser, not in real inboxes. Switching to a real email provider later is a settings change.
- Other emails: "forgot password", invites by email, alerts. Hatch can send them once this is in, but each is its own feature.
- Changing the email address on an account.
- Letting people look around Hatch before they confirm.

## Demo

Two minutes on staging, in a private browser window (a normal one may be signed in to another account, and Hatch would then ask you to sign out first).

1. **Sign up.** In the private window, open https://62-83-135-66.sslip.io, choose Create an account, and sign up with a made-up address such as `sara@hatch.test`. Hatch shows "Check your inbox" with that address.
2. **The email.** In a second tab of the same window, open the test mailbox at https://mail.62-83-135-66.sslip.io (user `hatch`; the password is `MAILPIT_PASSWORD` in `~/hatch/.env` on the server). On staging every email lands here instead of a real inbox. Open "Confirm your email for Hatch": one sentence, a "Confirm my email address" link, and "The link expires in 1 day".
3. **Confirm.** Click the link. It opens a new tab, and Sara lands on her new dashboard, signed in.
4. **With an invite (optional, one more minute).** As the owner, in a normal window, invite another made-up address from Settings → Team and copy the link. Open it in a fresh private window, create the account, confirm from the mailbox in a second tab of that window, and the link's tab lands on "… invited you to join …" with Join.
5. **The point to make:** Hatch never handles the password or the confirmation itself. The sign-in service does, so it's the same check every serious business tool has, and invites now only work for someone who has proved they own the address.

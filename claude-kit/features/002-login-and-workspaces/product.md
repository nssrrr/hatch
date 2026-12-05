# 002 Login and workspaces

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

Right now anyone who opens Hatch sees the same app, and there's no notion of "my business". A real customer needs their own private space: their bots, chats and templates, visible only to them and their team. Without accounts and separate workspaces, Hatch can't hold any real customer data, and the staging site is open to anyone.

## Who it's for

- Business owners signing up for Hatch for the first time.
- Team members (support agents, marketers) working in a business's workspace.
- Me, because every later feature (inbox, flows, templates) needs to know who is asking and for which business.

## What it does

People create an account and sign in through a secure, standard login page. Each new account gets its own workspace, the private space for that business. Everything they do in Hatch happens inside a workspace, and nobody can see or change a workspace they don't belong to. Signing out ends the session everywhere.

## User stories

- As a business owner, I want to sign up with my email and a password so that I can start using Hatch on my own.
- As a business owner, I want my own private workspace so that my customers' data is never visible to other businesses.
- As a returning user, I want to sign in and land straight back in my workspace.
- As a user in more than one workspace, I want to switch between them from the app so that I can help several businesses.
- As a user, I want to sign out so that nobody else can use my session on a shared computer.

## How it works for the user

1. Open Hatch. If you're not signed in, you're taken to the Hatch sign-in page.
2. First time: choose "Register", enter name, email and password. You're signed in and land in your new workspace, named after you.
3. The app shows who you are and which workspace you're in.
4. With more than one workspace, pick another from the workspace menu. The app switches over.
5. Choose "Sign out" to end the session.

## Business value

- It's the foundation for real customers: no business can trust Hatch with its chats without private workspaces.
- Built on a proven identity product, so password resets, account security and, later, "Sign in with Google" come without custom work.
- Workspaces are how Hatch will be sold: one business, one workspace, many team members.

## The fun part

- The first sign-in creates your workspace, like a nest being built: "Welcome to your nest".
- Your avatar (your initials on a coloured circle) appears in the app, like a social profile.

## How we'll know it works

- Someone new can sign up and reach their own workspace in under a minute.
- A user can't see or change another workspace's data, even by tampering with requests.
- Signing out really ends access: the back button doesn't get you back in.
- The same works on the staging site over HTTPS.

## Out of scope

- Inviting team members by email (needs an email service). Workspaces can have members, but adding them comes later.
- "Sign in with Google or Microsoft". The identity product supports it; we switch it on later.
- Email verification and password-reset emails, until an email service is connected.
- A Hatch-branded sign-in page. The standard look comes first, and branding comes later.
- Roles beyond owner and member.

## What was delivered

- Sign-up and sign-in on a standard, secure Hatch sign-in page, on the live site over HTTPS. Passwords are never handled by Hatch itself.
- Your first sign-in creates your own workspace, named after you ("Ahmad's workspace"), with you as its owner. Signing in again never creates duplicates, and a name or email change in your account shows up in Hatch.
- The side navigation shows your avatar (your initials), your name and your current workspace. The workspace menu lets you switch between workspaces, and Hatch remembers the one you used last.
- Every request for workspace data is checked: you can only ever work in a workspace you belong to. Tampering with the request is refused.
- Signing out ends the session in Hatch and on the sign-in page, and the back button doesn't get you back in.
- The status page still works without signing in.
- Not built yet (follow-ups): the "Welcome to your nest" moment on first sign-in, inviting team members, Google and Microsoft sign-in, a Hatch-branded sign-in page.

## Demo

About two minutes, on `https://62-83-135-66.sslip.io`.

1. Open the site in a private window. Hatch goes straight to its sign-in page, on its own secure address (`auth.…`). Point out the padlock.
2. Choose "Register", enter a name, email and password, and submit. You land on the Dashboard.
3. Point at the bottom of the side navigation: your initials in a yellow circle, your name, and "`<first name>`'s workspace" underneath. Click the workspace name to show the workspace menu.
4. Open `/status`: everything is running.
5. Show the workspace check: in the browser console, run the one-liner from `technical.md` (slice 4). It returns `[404, 403, 400]`: your workspace is let through, someone else's is refused, nonsense is rejected.
6. Click "Sign out". You're back on the sign-in page. Press back: Hatch sends you to sign in again.
7. Sign in with the same account. Same user, same workspace, nothing duplicated.

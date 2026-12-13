# 007 Template sync

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

WhatsApp only lets a business write first, or write again after a customer has been quiet for 24 hours, with a message template that WhatsApp approved beforehand. Businesses create those templates in Meta's own tools, wait for approval, and then have to remember which ones exist, which were approved, and which were rejected and why. Today Hatch knows nothing about them. When a chat's 24-hour window closes, Hatch can only say "you can't reply", and the team has to go elsewhere to find out what they're allowed to send.

## Who it's for

- Business owners and marketers, who create templates and want to see at a glance which ones are ready to use.
- Support agents, who need to know which messages they can send once a chat has gone quiet.

## What it does

Hatch brings in the business's WhatsApp templates and shows them in one place: what each one says, its language and category, and whether WhatsApp approved it, is still reviewing it, or rejected it and why. Pressing "Sync now" fetches the latest from WhatsApp, and when WhatsApp approves, rejects or pauses a template, Hatch updates it by itself. Each template is shown the way the customer will see it on their phone.

## User stories

- As a business owner, I want to see all my WhatsApp templates in Hatch so that I don't have to go to Meta's tools to check them.
- As a marketer, I want to see which templates are approved, pending or rejected, and why one was rejected, so that I know what to fix.
- As a marketer, I want a template's status to update when WhatsApp reviews it so that I don't have to keep checking.
- As a support agent, I want to see a template the way the customer will see it so that I know what I'm about to send.
- As a business owner, I want my templates to be there as soon as I connect my number so that I can start right away.
- As a business owner, I want other businesses' templates never to show up in my workspace, and mine never in theirs.

## How it works for the user

1. The business has connected its WhatsApp number in Settings (004).
2. Their templates are already there: connecting a number brings them in. Pressing "Sync now" fetches the latest from WhatsApp: "Fresh from WhatsApp: 3 new." or "All up to date", and "Synced 5 min ago" beside the button.
3. Each template is a card: its name, language and category, a coloured status (approved, in review, rejected, paused), and a phone-style preview of the message, with each blank ({{1}}) filled with WhatsApp's example and marked.
4. A rejected template says why, in plain words ("It reads like marketing, but its category isn't Marketing.").
5. They fix or create a template in Meta's WhatsApp Manager. When WhatsApp approves it, the card in Hatch turns green by itself, no sync needed.
6. Filters (All, Ready, In review, Rejected), each with its count, show only the templates they want. Sending one from a chat is 008.
7. A business with several WhatsApp Business accounts sees all their templates. If WhatsApp refuses one account (an access token that ran out, say), the others still sync, and Hatch names the number whose account was refused and how to fix it.

## Business value

- **For the customer's business:** one place to see every message they're allowed to send, with the reasons behind rejections. Less back and forth with Meta's tools, and fewer surprises when a chat's window closes.
- **For Hatch:** templates are the only way to reach customers outside the 24-hour window, so they're the gateway to everything outbound: re-opening chats (008), bots that write first and campaigns later. A business whose templates are in Hatch is a business that will send from Hatch.

## The fun part

- Status pills that feel like badges: green "Approved", yellow "In review", red "Rejected", and filters with counts.
- A small "Fresh from WhatsApp: 2 new, 1 updated." note after a sync.
- Each template's preview looks like a message on a phone, with the blanks as little yellow chips.
- The bird in the empty states: still an egg, pointing to Settings, when no number is connected yet; hatched, offering a sync, when there are no templates.

## How we'll know it works

- Every template in the business's WhatsApp account shows in Hatch after one sync, with the same status Meta shows.
- A status change in WhatsApp reaches Hatch within seconds, without a sync.
- Syncing twice in a row changes nothing.
- No workspace ever sees another workspace's templates.

## Out of scope

- Creating, editing or deleting templates from Hatch. That stays in Meta's WhatsApp Manager for now.
- Sending a template. That's 008, which reopens closed chats.
- Template quality ratings and category changes made by Meta.
- Syncing on a schedule. Sync happens when asked, and status changes arrive by themselves.
- Using templates in flows: 011's Send template step, built since.

## Demo

Two minutes, on staging with the Meta simulator (`https://sim.62-83-135-66.sslip.io`), signed in to a workspace with Sunny Side Bakery connected.

1. Open **Templates**. Sunny Side Bakery's templates are there as cards, each one previewed like a message on a phone, with its blanks filled with examples. "Synced … ago" shows next to **Sync now**.
2. Click the **Rejected** filter: `free_bread`, with WhatsApp's reason in plain words. Back to **All**.
3. Press **Sync now**: "All up to date. Nothing changed since the last sync."
4. On the simulator's page, in Templates, submit a new template for Sunny Side Bakery (say `spring_menu`, Marketing). Press **Sync now** in Hatch: "Fresh from WhatsApp: 1 new." It shows as In review.
5. On the simulator, approve it. Reload Hatch's Templates without syncing: it's Approved now. WhatsApp told Hatch by itself.
6. Reject another on the simulator with a reason, and reload: it's Rejected, and says why.
7. Point out: another workspace (Nest Fitness) never sees any of these.

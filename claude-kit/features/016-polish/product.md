# 016 Polish

> **Status:** in progress · Technical side: [technical.md](technical.md)

## The problem

Hatch does everything it promises, but a few rough edges make it feel less finished than it is:

- Buttons look slightly different from page to page.
- The banner on a chat the team has sits flush against the messages.
- A long chat loads all of its history before showing anything.
- A brand-new workspace's dashboard says "get started" twice.
- In the flow builder, a step added from the palette can land on top of another one, and steps with buttons or a list cut their own message short.
- The inbox doesn't use the width of a big screen.
- On a phone, you can't switch workspace.

None of these stops anyone from working. Together they're the difference between a demo and a product a business trusts.

## Who it's for

- Support agents working the inbox all day, often in long chats.
- New business owners setting up their first workspace.
- Anyone building bots in the flow builder.
- People who check Hatch on their phone.

## What it does

- Every button in Hatch has the same look: one main action, quieter secondary ones.
- The banner on a team chat sits in its own space above the messages.
- Opening a chat shows its newest messages straight away. Older ones load as you scroll up, without the chat jumping.
- A new workspace sees one clear list of first steps on the dashboard instead of two overlapping messages.
- New steps in the builder land in free space. Steps with buttons or a list are wide enough to show their message and their choices.
- The inbox grows with the screen.
- The workspace switcher works on phones.

## User stories

- As a support agent, I want a long chat to open instantly so that I can answer the customer without waiting.
- As a support agent, I want to scroll back through a chat's history so that I can see what was said before.
- As a new business owner, I want one clear list of first steps so that I know what to do next.
- As a bot builder, I want new steps to appear where I can see them so that I don't lose one under another.
- As a business owner on my phone, I want to switch workspace so that I can check another business's chats.

## How it works for the user

1. Open the inbox and pick a long chat: the newest messages appear at once, at the bottom.
2. Scroll up: older messages load above, and what you were reading stays where it was.
3. Take over a chat: the banner sits in its own space above the messages.
4. Sign up with a new workspace: the dashboard shows the getting-started checklist as the first thing to do, with the bird.
5. In the builder, click a step in the palette a few times: each new step lands in free space.
6. On a phone, open the account menu and switch workspace.

## Business value

- Agents in busy inboxes save time on every chat they open, and the inbox stays fast as history grows.
- New users who see one clear next step are more likely to finish setting up, which is what turns a sign-up into a customer.
- A consistent, finished look is what a business judges before trusting Hatch with its customers.

## The fun part

The bird stays in the first-run dashboard, next to the checklist. Nothing else here is meant to be fun: polish should feel invisible.

## How we'll know it works

- A chat with hundreds of messages opens as fast as one with five.
- A new workspace's dashboard shows one call to action, not two.
- No page has a button that looks out of place.

## Out of scope

- Searching a chat's history.
- Unread counts and paging the chat list itself (only a chat's messages are paged).
- A full redesign of the builder for phones.
- Deleting bots.

## Demo

Fill this in when the feature is done.

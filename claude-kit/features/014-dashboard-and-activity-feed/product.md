# 014 Dashboard and activity feed

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

When someone opens Hatch today, the first page they land on is a placeholder. A business owner who set up bots last week has no way to see, at a glance, what happened since: did the bots talk to anyone, did a teammate publish a new version, did the number stay connected? They have to dig through the inbox and the flow list to piece it together, and the good news (the bot handled its 50th chat) goes unnoticed.

## Who it's for

- Business owners, who want to know their bots are working without opening every chat.
- The person who builds the bots, who wants to see the effect of what they published.
- Team members sharing a workspace, who want to see what the others changed.

## What it does

The dashboard becomes the home page of a workspace. Its main part is an **activity feed**, a timeline like a social app's: "Ahmad published Welcome Bot (version 3)", "Sunny Side Bakery's number is connected", "Your first customer message arrived 🎉", "Welcome Bot has handled 50 chats 🎉". Above it, three **quick numbers**: live bots, messages this week and chats the bots finished this week, where a week is the last 7 days.

## User stories

- As a business owner, I want to see what happened in my workspace since I last looked so that I know my bots are working.
- As a team member, I want to see who published or turned off a bot, and when, so that I'm not surprised by a change.
- As a bot builder, I want to be told when a bot reaches a milestone so that I can see my work paying off.
- As a new user, I want the dashboard to tell me what to do first when nothing has happened yet so that I'm not looking at an empty page.

## How it works for the user

1. They sign in and land on the dashboard of their workspace.
2. If nothing has happened yet, the bird says the nest is quiet and points them to their first steps: connect a number, hatch a bot.
3. Once things happen, the feed shows them newest first, each with the person's initials (or the bird, when no one did it), a short sentence and "5 min ago". Milestones stand out in the brand's yolk colour with a 🎉.
4. The quick numbers at the top show how the bots are doing this week.
5. Clicking an item about a bot opens that bot in the builder.

## Business value

- For the customer: confidence that the bots are working, without checking chats one by one, and a shared view of what the team changed.
- For Hatch: the dashboard is the first thing people see on every visit. Showing progress and milestones gives them a reason to come back (retention), and it's the base for the XP, badges and onboarding checklist that come next.

## The fun part

The feed reads like a social timeline, not an audit log: friendly sentences, emoji on milestones, the bird in the empty state. Milestones get a highlighted card: the first customer message, the workspace's 10th, 50th, 100th and 500th message and every 1000th after, and the same for each bot's finished chats. It stays calm: routine events are one line each, and nothing pops up over the user's work.

## How we'll know it works

- The dashboard is the most visited page after sign-in.
- People who see a milestone come back within a week more often than those who don't.
- For the demo: every event shown happened, with the right name and time, and nothing appears twice.

## Out of scope

- XP, levels, badges, streaks and the onboarding checklist (the next feature).
- Charts and detailed analytics over time.
- Filtering or searching the feed, and notifications by email or push.
- A live feed that updates without a reload.
- An item for every single message: messages show as counts and milestones only.

## Demo

On staging, in Sunny Side Bakery's workspace, with the Meta simulator open in a second tab.

1. Open the Dashboard. Point out the three numbers and the feed: who published or turned off which bot, and when. Click a bot's name to show it opens in the builder, then come back.
2. In the simulator, send "greet" as a customer. Greeting Bot answers in the simulator's phone.
3. Reload the Dashboard: "Messages this week" and "Chats finished this week" have gone up by one.
4. To show a milestone live, keep sending "greet" until Greeting Bot's count reaches the next milestone (it's at 10 now, so 50), or use a fresh workspace, where the first message and the 10th give one each. The milestone appears highlighted with the bird.
5. In a new workspace with nothing in it, show the quiet nest: the egg, and the two first steps, Connect a number and Hatch a new bot.

What it shows: the team's changes and the bots' results in one place, without opening a single chat.

## What changed from the plan

- A bot milestone says "has handled", not "just handled", since it stays in the feed long after.
- Messages and chats are counted from the day this went live; older ones aren't counted.

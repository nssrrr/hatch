# 015 Gamification

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

Setting up a chatbot platform takes several steps: connect a number, build a bot, publish it, answer the chats it hands over. New users don't know what comes next, and many stop halfway. Teams that are up and running get no sense of progress either: the platform looks the same on day 60 as on day 1, so there's little pull to come back and improve their bots.

## Who it's for

- New users setting up their first workspace, who need to know the next step.
- Business owners and their teams, who want to see their progress and keep good habits, such as answering chats every day.

## What it does

A light layer of progress on top of the work people already do in Hatch:

- **Badges** for milestones: number connected, first bot live, first customer message, first reply from the inbox, first template sent, a bot's first finished chat, 100 messages. Each new badge also appears in the activity feed.
- **A getting-started checklist** with a progress bar, until the basics are done.
- ~~**Streaks**~~ and ~~**a badge in the go-live celebration**~~ were planned and dropped on 2026-12-12: badges and the checklist were enough.

Workspaces that were already using Hatch get the badges for what they had already done, so their checklist starts true: a connected number, a live bot, a first customer message, a bot's first finished chat. The first reply and the first template sent from the inbox count from the day badges arrived.

There are no points (XP) and no levels: they were taken out on 2026-12-12 (see the technical doc).

## User stories

- As a new user, I want a checklist of first steps so that I know what to do next and can see how far I've come.
- As a business owner, I want to see the badges my team has earned so that I feel their work paying off.
- As a bot builder, I want a badge and a small celebration when I hit a milestone so that I enjoy reaching it.

## How it works for the user

1. On the dashboard, a new workspace sees a checklist: connect your number, hatch your first bot, get your first customer message, reply from the inbox, send a template.
2. As they do each step, it's ticked and the progress bar fills, and the feed says which badge they earned.
3. Badges they've earned show on the dashboard; the ones still to get are greyed out, so they know what to aim for.
4. When the checklist is done, it goes away and the badges take its place.

## Business value

- For customers: a clear path to a working setup, and a gentle push to keep their bots and replies going.
- For Hatch: more workspaces finish setting up (activation), and teams come back more often (retention). Both matter more than any single feature.

## The fun part

This is the fun part: badges and the feed's small celebrations, with the mascot. It stays calm and professional: badges show on the dashboard and in the celebration, never as pop-ups in the middle of work, and nothing is lost by ignoring them.

## How we'll know it works

- More new workspaces finish the checklist, and faster.
- For the demo: a badge is earned once, and the checklist matches what the workspace has done.

## Out of scope

- Points per person and leaderboards between team members: progress belongs to the workspace.
- Rewards, prizes or anything with money value.
- Points (XP) and levels: taken out on 2026-12-12.
- Notifications outside Hatch (email, push) about streaks or badges.
- Streaks and a badge in the go-live celebration: dropped on 2026-12-12.

## Demo

How to show this feature in two minutes, on staging (`https://62-83-135-66.sslip.io`):

1. Open the **Dashboard**. Beside the feed: **Getting started** at 3 of 5, with the bar, and **Badges** at 4 of 7. Point out the earned ones (with their dates) and the greyed-out ones, each saying how to earn it.
2. Click **Reply from the inbox** in the checklist. Open a chat that's still in its 24-hour window and send a reply.
3. Back on the Dashboard: the step is ticked, the bar has moved, **First reply** is in colour, and the feed says "You earned the First reply badge 🏅".
4. From the same chat, **Send a template**. Back on the Dashboard the checklist is complete, so it's gone, and the badges show 6 of 7.
5. Switch the theme to show it works in dark too.

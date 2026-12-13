# 012 Hand over and Delay

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

A bot can answer the easy questions, but sooner or later a customer needs a person: a complaint, a changed order, a question the bot wasn't built for. Today the bot can't pass the chat on. Worse, when someone from the team does step in and reply from the inbox, the bot keeps answering too, so the customer gets two voices at once.

Bots also answer instantly, every time. A business can't say "we'll remind you in an hour" or space out a welcome sequence, so every message arrives in one burst.

## Who it's for

- Business owners and marketers who build bots.
- Support agents who answer chats in the inbox.
- The customers in those chats.

## What it does

Two new steps for the flow builder, and a calmer inbox:

- **Hand over:** the bot passes the chat to the team and goes quiet. The builder can add a note for the team ("Wants to change an order"). In the inbox the chat is marked as needing a person, with the note.
- **Take over and hand back:** an agent can take any chat from the bot, and replying to a customer takes it over automatically, so the bot never talks over a person. When the agent is done, "Hand back to the bots" lets bots answer that customer again.
- **Delay:** the bot waits a set time (a few minutes up to a day) before its next step, for reminders and follow-ups ("Your table is in an hour, see you soon!").

## User stories

- As a business owner, I want my bot to hand a chat to my team when it can't help, so the customer is never stuck with a bot.
- As a support agent, I want to see which chats the bot handed to us and why, so I can pick them up first.
- As a support agent, I want the bot to stay quiet while I'm talking to a customer, so the customer hears one voice.
- As a support agent, I want to give the chat back to the bot when I'm done, so it can answer that customer again next time.
- As a marketer, I want the bot to wait before a follow-up message, so a sequence feels natural instead of arriving in one burst.

## How it works for the user

1. In the flow builder, they drag **Hand over** onto the canvas at the end of a path ("Talk to us" on a Buttons step, say), and can write a note for the team. A Send message before it tells the customer what happens next ("Someone from our team will be with you shortly").
2. They drag **Delay** between two steps and set how long: minutes or hours, up to 24 hours.
3. They publish. Hatch checks the delay fits in a day.
4. A customer reaches the Hand over step. The bot stops. In the inbox, the chat shows a "Handed to your team" banner with the bot's name and the note, and a mark in the chat list.
5. An agent replies. The chat becomes the team's ("Ahmad took over this chat"), and the bot stays quiet whatever the customer writes, even a keyword. An agent can also press **Take over** on any chat a bot is handling. If the bot was waiting for an answer, that conversation with the bot ends.
6. When they're done, the agent presses **Hand back to the bots**. The customer's next message can start a bot again.
7. On a Delay, the customer gets nothing for the set time, then the bot carries on, at most about 15 seconds after the time is up. Anything the customer writes in the meantime shows in the inbox, and the bot carries on as planned. After a long wait, a plain message only reaches the customer within 24 hours of their last message; a template always does.

## Business value

- Customers who need a person get one, so a bot never becomes a dead end. That's the main worry businesses have about chatbots, so it matters for winning them over (activation).
- Agents and bots stop talking over each other, which makes the inbox safe to use next to live bots.
- Delays make bots feel human and open up reminders and follow-ups, a reason to build more bots (retention).

## The fun part

- The Hand over card shows the bird passing the chat to a person ("🐦 → 🙋 Your team takes it from here"), and the inbox banner reads like a social post: "🐦 Help Bot handed Casey Moore to your team · just now", with the bot's note under it.
- The Delay card reads like a little timer: "⏳ Waits **1 minute**, then carries on".
- Not built yet: the bird flying back onto the chat on hand back, and a "Team player" badge for the first chat a bot hands over (milestone 6).

## How we'll know it works

- How many handed-over chats an agent picks up, and how fast. Good: most within the business's opening hours.
- How often an agent and a bot both answer within a minute of each other. It should be zero.
- How many published bots use Delay.

## Out of scope

- Assigning a chat to a specific agent, queues and opening hours: every handed-over chat goes to the whole team.
- Handing a chat back on its own after some time with no activity. The agent hands it back by hand. It's an open question for later.
- Delays longer than 24 hours, and waiting until a time of day ("tomorrow at 9").
- Notifications outside Hatch (email, push) when a chat is handed over.

## Demo

On staging, with the simulator's phone open next to Hatch. About two minutes.

1. **Hand over.** Open Help Bot in the builder: "help" → a message → Hand over with the note "{{contact.name}} wants a person". Point out that nothing can follow Hand over.
2. On the phone, as a customer the bots answer, send "help". The bot answers. In the inbox the chat gets the yolk **Team** pill and the banner "Help Bot handed … to your team" with the note.
3. Send "pickup" from the phone: it shows in the inbox, and no bot answers.
4. **Hand back.** Press **Hand back to the bots**. Send "pickup" again: Pickup Bot asks "Pick up or delivery?".
5. **Replying takes over.** Reply from the inbox before tapping anything. The banner says "<your name> took over this chat", and tapping "Pick up" now gets no bot answer.
6. **Delay.** Open Remind Bot: "remind" → "We'll remind you in a minute." → **Waits 1 minute** → "{{contact.name}}, here's your reminder!". Hand the chat back, send "remind", then "pickup": nothing starts. About a minute later the reminder arrives with the customer's name.

To reset: hand the demo chat back to the bots.

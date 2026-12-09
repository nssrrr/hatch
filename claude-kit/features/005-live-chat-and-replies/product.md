# 005 Live chat and replies

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

Since 004, customers' WhatsApp messages land in Hatch's inbox, but nobody can answer them there. To reply, someone has to pick up the business phone and type the answer on WhatsApp itself, so the conversation lives in two places and the team can't see who answered what. The inbox also only catches up every few seconds, and nobody can tell whether a customer has actually seen an answer.

WhatsApp has one more rule that catches businesses out. A business can write freely to a customer only for 24 hours after that customer's last message. After that, only pre-approved templates are allowed, and a free message simply fails.

## Who it's for

- Support agents, who answer customers all day and need it to feel like a messaging app.
- Business owners, who want every answer to go out from one shared place, with a record of who sent it.

## What it does

Agents reply to customers straight from Hatch's inbox. The answer goes out over the business's WhatsApp number, and the customer sees it on their phone like any other WhatsApp message. Each reply shows its progress with ticks, as WhatsApp does: sending, sent, delivered, read. If it fails, Hatch shows why. New messages and tick changes appear the moment they happen, without refreshing. Hatch also keeps track of the 24-hour rule for every chat, so agents know how long they can still reply freely, and it never lets them send a message WhatsApp would refuse.

## User stories

- As a support agent, I want to reply to a customer from the inbox so that I don't need the business phone.
- As a support agent, I want to see whether my reply was delivered and read so that I know whether to follow up.
- As a support agent, I want to know why a reply failed so that I can fix it or try another way.
- As a support agent, I want new messages to appear the moment they arrive so that customers don't wait on me.
- As a support agent, I want to see how long I can still reply to a chat so that I answer in time.
- As a business owner, I want every reply to show who sent it so that the team can see who handled what.
- As a business owner, I want Hatch to stop messages WhatsApp would refuse so that we don't break WhatsApp's rules.

## How it works for the user

1. A customer writes to the business. Within a second the chat jumps to the top of the inbox, without a refresh.
2. The agent opens it and sees how long the chat stays open for replies above the reply box, for example "Reply window: 23 hours left".
3. They type an answer and press Enter (Shift+Enter for a new line). The bubble appears at once with a small clock and the agent's name, then one tick when WhatsApp has it.
4. Two ticks appear when it reaches the customer's phone, and they turn teal when the customer reads it.
5. If WhatsApp refuses the message, the bubble shows a warning and "Not sent:" with the reason.
6. Once 24 hours have passed since the customer's last message, the reply box is replaced by a card: "The 24-hour window has closed", and why. Sending a template to reopen the chat comes with templates, the next milestone.

## Business value

- **For the customer's business:** one shared inbox for every WhatsApp conversation, with a record of who answered and whether the customer saw it. Answering is faster, and nothing gets lost on someone's phone.
- **For Hatch:** this makes the inbox something a team uses every day, not just a window. It completes the first real demo: a customer messages the business and an agent answers from Hatch, live. It's also the base that bots (milestone 4) will hand chats over to.

## The fun part

- Ticks that change colour when the customer reads the reply, like any messaging app, so the inbox feels familiar from the first reply.
- A soft countdown above the reply box ("Reply window: 23 hours left") instead of an error after the fact.

## How we'll know it works

- A reply typed in Hatch reaches the customer's phone within a couple of seconds.
- Ticks match what the customer's phone shows: delivered when it arrives, blue when they read it.
- A new customer message appears in the open inbox within a second, without refreshing.
- No free message is ever sent outside the 24-hour window. Hatch blocks it before WhatsApp has to.
- A reply never goes out twice, even if the agent double-clicks or the network stutters.

## Out of scope

- Templates, including sending one to reopen a chat after 24 hours. That's milestone 3.
- Bots and taking a chat over from a bot. Bots arrive in milestone 4; taking over comes with them.
- Pictures, voice notes, documents and other non-text replies.
- Typing indicators, reactions and replying to a specific message.
- Assigning chats to agents, unread counts and filters.
- A celebration for the team's first reply. That comes with badges and XP, in milestone 6.

## Demo

Two minutes on staging, with the Meta simulator standing in for Meta and the customer's phone (staging points at it, see `infra/simulator/README.md`). Have two windows side by side: Hatch's Inbox (`https://62-83-135-66.sslip.io/inbox`, signed in, Sunny Side Bakery connected) and the simulator (`https://sim.62-83-135-66.sslip.io`, user `hatch`). If the simulator was restarted since the last demo, connect the number again in Settings first: the simulator forgets subscriptions.

1. **Live in.** On the pretend phone, as Robin, write to Sunny Side Bakery: "Is the shop open tomorrow?". Within a second Robin's chat jumps to the top of Hatch's inbox. No refresh, no waiting.
2. **The window.** Open Robin's chat. Above the reply box: "Reply window: 24 hours left".
3. **Reply.** Type "Yes, from 7 until 2!" and press Enter. The bubble shows at once with a clock and your name. Watch the ticks: one tick, then two as it reaches the phone. The reply is on the pretend phone too.
4. **Read.** Open Robin's chat on the pretend phone. A second later the ticks in Hatch turn teal.
5. **The 24-hour rule.** Open a chat whose customer last wrote more than a day ago (Lina's on staging). There's no reply box, only "The 24-hour window has closed" and why: WhatsApp only allows templates now. Hatch won't let anyone send what WhatsApp would refuse.

With real Meta instead: switch staging back (two lines in `~/hatch/.env`, then a redeploy) and use a phone registered with the test number. The steps are the same; step 5 needs a chat that's been quiet for a day.

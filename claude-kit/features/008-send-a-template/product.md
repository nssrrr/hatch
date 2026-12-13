# 008 Send a template

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

WhatsApp only lets a business write freely to a customer for 24 hours after the customer's last message. After that, the chat in Hatch is locked: the agent sees "The 24-hour window has closed" and can't do anything about it. The only way back in is an approved message template, and until now Hatch could show templates but not send them. So a customer who asked about an order on Monday and gets an answer ready on Wednesday is simply out of reach from Hatch.

## Who it's for

Support agents and business owners who answer customers in the inbox.

## What it does

From any chat, the agent picks one of the business's approved templates, fills in its blanks (the customer's name, an order number), sees exactly what the customer will get, and sends it. It shows up in the chat like any other message, with its ticks. When the customer answers, or taps one of the template's quick-reply buttons, the chat is open again and the agent can reply freely.

## User stories

- As a support agent, I want to send an approved template from a closed chat so that I can reach a customer who wrote more than a day ago.
- As a support agent, I want to fill in a template's blanks and see the message before I send it, so that I never send "Hi {{1}}".
- As a support agent, I want the template I sent to appear in the chat with its delivery ticks, so that I know it arrived.
- As a business owner, I want only templates Meta approved to be offered, so that nobody on my team sends something that will be refused.

## How it works for the user

1. In the inbox, the agent opens a chat whose window has closed. Instead of a dead end, the composer offers **Send a template**. (It's also there while the window is open.)
2. A picker lists the approved templates for the number this chat is on, each with its preview.
3. The agent picks one. Each blank gets its own field, empty, with WhatsApp's example as a hint ("e.g. Robin"). The preview fills in as they type. Templates that need a picture or a file are listed but greyed out.
4. **Send** stays disabled until every blank is filled. They send.
5. The template appears in the chat as a sent message, with the header, footer and buttons the customer sees, and its ticks move to delivered and read. Sending it also means the team now has the chat: the bots stay quiet in it until someone hands it back (012).
6. The customer taps "On my way". It arrives in the chat as their reply, the window is open again, and the agent can write freely.

## Business value

- **For the customer:** no customer is ever out of reach. Follow-ups, order updates and "we found your size" messages can go out days later, from the same shared inbox, by anyone on the team.
- **For Hatch:** this completes milestone 3 and makes the inbox a full replacement for the WhatsApp Business app, not just a 24-hour one. It's also the foundation for bots that write first (a Send template step, 011) and campaigns later.

## The fun part

The closed-window notice stops being a dead end: it says "Send one to say hi again: you can reply freely once they answer", with a big yellow **Send a template** button. The customer's tap on a quick reply shows in the chat as "↩ Quick reply". Later, "first template sent" is one of the badges in CLAUDE.md's gamification list (milestone 6).

## How we'll know it works

- An agent can reach a customer whose window closed, in under a minute, without leaving Hatch.
- No template send is refused by Meta for a missing blank or an unapproved template: Hatch catches both before sending.
- The customer's reply to a template reopens the chat, every time.

## Out of scope

- Templates with an image, video or document header: they need a file to send with them. The picker shows them, greyed out, "needs a file, coming later".
- Link buttons whose address has a blank in it, and one-time-password templates.
- Sending a template to someone who has never written to the business (a new chat from a phone number). The inbox only has chats customers started.
- Sending a template from a bot (011's Send template step, built since) and bulk sends (campaigns).
- Creating or editing templates: that stays in WhatsApp Manager.

## Demo

Two minutes, on staging with the Meta simulator, signed in to a workspace with Sunny Side Bakery connected. Have the simulator's page open beside Hatch, its pretend phone set to a customer whose chat has been quiet for over a day (Lina Haddad).

1. In Hatch's **Inbox**, open Lina's chat. The reply box is gone: "The 24-hour window has closed", with **Send a template**.
2. Press it. Only the bakery's approved templates are offered; one with a picture header is greyed out, "Needs a file, coming later".
3. Pick `order_ready`. Type "Lina" and "#2001" into its two fields: the preview fills in as you type. **Send template** only lights up once both are filled. Send.
4. The template is in the chat straight away, then its ticks turn to delivered. On the simulator's phone, Lina has it, with its header, footer and the buttons "On my way" and "Need more time". The ticks in Hatch turn read.
5. On the phone, tap **On my way**. In Hatch, Lina's reply shows "↩ Quick reply", the closed-window notice is gone, and the reply box is back: "Reply window: 24 hours left".
6. Point out: against real Meta (2026-12-12), Meta accepted the same send; it's held back only until Meta verifies the business.

# 004 Connect a number and receive messages

> **Status:** in progress · Technical side: [technical.md](technical.md)

## The problem

Hatch can't do anything for a business until it's connected to their WhatsApp Business number. Right now customers message the business on WhatsApp and Hatch never sees it. Every later feature (the live inbox, bots, templates) starts with the same two things: the business connects its number, and customer messages arrive in Hatch.

## Who it's for

- Business owners setting Hatch up for the first time.
- Support agents, who need to see what customers are saying.
- Me, because this is the first time real customer data flows through Hatch, and it's the foundation of the first real demo.

## What it does

A business connects its WhatsApp Business number to its Hatch workspace. From then on, every message a customer sends to that number shows up in Hatch's inbox within seconds: who sent it, what they said and when, grouped into one conversation per customer. Each business only ever sees its own customers' messages.

## User stories

- As a business owner, I want to connect my WhatsApp Business number to my workspace so that Hatch can see my customers' messages.
- As a business owner, I want to see that my number is connected, and which number it is, so that I know Hatch is set up correctly.
- As a support agent, I want customer messages to appear in Hatch's inbox, one conversation per customer, so that I can see who needs help.
- As a business owner, I want to be sure no other business on Hatch can ever see my customers' messages.

## How it works for the user

1. Go to Settings and choose "Connect your WhatsApp Business account".
2. Enter the details from Meta's WhatsApp setup page (the phone number ID, the business account ID and an access token). Hatch checks them with Meta, then shows the connected number with its name.
3. A customer sends a WhatsApp message to that number.
4. Open the Inbox: the customer's conversation appears at the top with their name, the message and the time. Open it to read the whole conversation.

## Business value

- It's the first moment Hatch does something real for a business: their customers' messages, in one place.
- It unlocks everything else on the roadmap: replying, bots and templates all build on it.
- It makes the first real demo possible: send a WhatsApp message from a phone and watch it appear in Hatch.

## The fun part

- Connecting a number is a small celebration: "Your number is connected 🐣" with the mascot.
- Conversations look like a messaging app: avatars with initials, the latest message, and how long ago it arrived.

## How we'll know it works

- A business can connect a number in under five minutes with the details from Meta's dashboard.
- A message sent from a phone shows up in the inbox within a few seconds.
- A message Meta sends twice shows up once.
- A second workspace never sees the first one's conversations.

## Out of scope

These come in 005 (live chat and replies):

- Replying from Hatch.
- Messages appearing instantly without the inbox refreshing.
- Delivery and read ticks.
- The 24-hour reply window.

Later:

- Pictures, voice notes, documents and other non-text messages. They show as "not supported yet" for now.
- Connecting with one click through Meta's own sign-up popup (Embedded Signup).
- Disconnecting or replacing a number.

## Demo

Fill this in when the feature is done.

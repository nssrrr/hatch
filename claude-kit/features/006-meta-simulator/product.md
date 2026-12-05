# 006 Meta simulator

> **Status:** in progress · Technical side: [technical.md](technical.md)

## The problem

To see Hatch working, someone has to send a real WhatsApp message from a real phone to a real business number. Meta's free test number only talks to five phones that were registered in advance, and anything beyond that (more numbers, more customers, approved templates at scale) needs a verified business. That makes every test slow, every demo depend on whose phone is in the room, and some situations (a customer who wrote 25 hours ago, the same message arriving twice) almost impossible to show on purpose.

## Who it's for

- The Hatch team: building and testing Hatch without phones or Meta paperwork.
- Anyone watching a demo: examiners, and later early customers who want to see a bot work before connecting their own number.

## What it does

A practice version of Meta that Hatch can't tell apart from the real one. It comes with ready-made pretend businesses, each with its own number, and a pretend phone on screen. Type a message on the phone as any customer you like, and it reaches Hatch exactly as a real WhatsApp message would. It also makes the awkward things happen on demand: the same message delivered twice, a delivery Hatch has to retry, a message from yesterday.

## User stories

- As a developer, I want to send a message as a made-up customer so that I can test the inbox without my phone.
- As a developer, I want to connect a pretend business number in Hatch so that I can test connecting without a verified business.
- As a developer, I want a second pretend business so that I can check one workspace never sees another's chats.
- As a developer, I want Meta's awkward behaviour (duplicates, retries, old messages) on a button so that I can prove Hatch handles it.
- As a presenter, I want a demo that works the same every time, whoever's phone is in the room.

## How it works for the user

1. Open the simulator. It shows its pretend businesses, each with the details Hatch asks for when connecting a number.
2. In Hatch, go to Settings and connect one of them, copying those details across. Hatch shows it as connected, just like a real number.
3. Back in the simulator, pick or invent a customer on the pretend phone and type a message.
4. The message arrives in Hatch, and the simulator shows that Hatch received it.

## Business value

- **For Hatch:** every later feature (live chat, templates, flows) can be built and shown without waiting on Meta. Demos stop depending on luck.
- **Quality:** the situations that cause real bugs in messaging products (duplicates, retries, the 24-hour rule) get tested on purpose instead of hoped for.
- **Later, maybe:** the same idea could become a "try your bot before connecting" sandbox for customers, which would make it easier to get started. Not part of this feature.

## The fun part

None needed: it's a workbench. The pretend businesses and customers get friendly made-up names, so demos read well.

## How we'll know it works

- A message typed on the pretend phone shows up in Hatch within a few seconds, every time.
- Connecting a pretend number in Hatch works, and wrong details give the same kind of error real Meta gives.
- No feature from here to milestone 4 waits on a phone or on Meta to be tested.

## Out of scope

- Hatch replying to the pretend phone, read ticks and the 24-hour rule on sending. They come with live chat (005), which adds them to the simulator.
- Templates. They come with milestone 3.
- Pictures, voice notes and other media files.
- Letting customers use the simulator.

## Demo

Filled in when the feature is done.

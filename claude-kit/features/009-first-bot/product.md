# 009 First bot

> **Status:** in progress · Technical side: [technical.md](technical.md)

## The problem

Since milestone 2, every WhatsApp message a business gets lands in Hatch's inbox, and a person has to answer it. Most of those messages are the same few questions: opening hours, prices, "is my order ready?". A small team spends its day typing the same answers, customers wait for them, and anything that arrives after closing waits until morning.

Businesses want a bot that answers the easy messages on its own. But the tools that build bots usually expect a developer, and a business owner can't hand a bot to a customer without seeing exactly what it will say.

## Who it's for

- Business owners, who know what customers ask and want those answers to go out on their own, day and night.
- Marketers, who want a keyword like "MENU" or "OFFER" to send the right message every time.
- Support agents, who want the bot to take the repeat questions and to see in the inbox what it said.

## What it does

A business draws its bot as a small map of steps on a canvas: drag a step in from the side, drop it, and join the steps with a line to set the order. The first bot has two kinds of step. A **trigger** decides when the bot starts, for example when a customer writes "hi" or "menu". A **send message** step answers, and can greet the customer by name. When the bot looks right, the business presses **Publish** and the bot goes live on its WhatsApp number. From then on, a customer who writes a matching word gets the bot's answer within seconds, and the conversation shows up in the inbox with the bot's messages marked as the bot's. The bot can be turned off with one click.

This is the first of three: variables, conditions, reading the customer's answers and asking questions come next (010), then buttons, templates, handing a chat to a person and waiting (011).

## User stories

- As a business owner, I want to build a bot by dragging steps onto a canvas so that I don't need a developer.
- As a business owner, I want to choose the words that start my bot so that it only answers what it's meant to.
- As a business owner, I want my bot to greet customers by name so that it feels personal.
- As a business owner, I want Hatch to tell me what's wrong with my bot before it goes live so that customers never get a broken one.
- As a business owner, I want to switch my bot off in one click so that I can stop it straight away if something's wrong.
- As a business owner, I want my unfinished bot saved as I go so that I can come back to it later.
- As a support agent, I want to see the bot's messages in the inbox so that I know what the customer has already been told.

## How it works for the user

1. On the Flows page, they press **Hatch a new bot** and give it a name, say "Welcome Bot". The builder opens with a trigger already on the canvas.
2. They click the trigger and type the words that should start the bot: "hi", "hello", "menu".
3. They drag a **Send message** step from the side panel onto the canvas, and type the answer: "Hi {{contact.name}}! We're open 8 to 6, Monday to Saturday."
4. They drag from the trigger's dot to the new step, and a line joins them. Steps can be moved around, and the canvas can be dragged and zoomed. Everything is saved as they go.
5. They press **Publish**. If something's missing, for example a step with no text, Hatch highlights that step and says what to fix. If all is well, the bird hatches with a little celebration, and the bot shows as **Live**.
6. A customer writes "hi" to the business on WhatsApp and gets "Hi Sam! We're open 8 to 6…" within seconds.
7. In the inbox, the chat shows the customer's "hi" and the bot's answer, marked with the bird, with the usual ticks.
8. To stop the bot, they press **Turn off**. Customers writing "hi" then go only to the inbox, as before.

## Business value

- **For the customer's business:** the repeat questions answer themselves, at any hour, with exactly the words the business chose. The team spends its time on the conversations that need a person, and still sees everything the bot said.
- **For Hatch:** this is the heart of the product. A business that has hatched a bot it relies on keeps coming back, and every later feature (variables, buttons, templates, webhooks, databases) grows the same builder. It's also the moment the demo turns from "a shared inbox" into "a no-code chatbot platform".

## The fun part

- The create button says **Hatch a new bot**, and publishing hatches it: the egg cracks, the bird pops out, and a little confetti falls. "Welcome Bot hatched! It's answering on your WhatsApp number."
- Dragging steps and drawing lines between them should feel smooth and a bit satisfying, like arranging cards on a table.
- An empty Flows page shows the egg, waiting: "No bots hatched yet."
- In the inbox, the bot's messages carry the bird as their avatar.

## How we'll know it works

- Someone who has never seen Hatch hatches and publishes a working bot in under five minutes, without help.
- A customer's matching message gets the bot's answer within a couple of seconds.
- A bot with a missing piece can't be published, and the message says which step to fix.
- A customer never gets the same bot answer twice for one message, even when WhatsApp or Hatch delivers it twice.
- Turning a bot off stops it at once: the next matching message gets no bot answer.

## Out of scope

- Variables, conditions, reading the customer's answer, asking a question and waiting for the reply: 010.
- Buttons and lists, templates, handing a chat to a person, waits and delays: 011.
- Triggers other than keywords (first message ever, any message, button replies): later, with trigger rules.
- Choosing which WhatsApp number a bot answers on: a live bot answers on all of the workspace's numbers.
- Webhooks and databases: milestone 5.
- Deleting a bot, copying one, and its run history: later.

## Demo

Filled in when the feature is done.

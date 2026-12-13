# 010 Variables and logic

> **Status:** done (2026-12-10) · Technical side: [technical.md](technical.md)

## The problem

Since 009, a bot can answer a keyword with a fixed message. That covers opening hours, but not much else. The questions businesses really want a bot to handle need a conversation: "What's your order number?", "How many people is the table for?", "Would you like the menu?". The bot has to ask, wait for the answer, remember it, and say something different depending on what the customer said.

Today a business can't build any of that. Every customer gets the same message whatever they write, and anything that needs a second message goes to a person.

## Who it's for

- Business owners, who want the bot to collect the details a person would otherwise ask for (a name, a number of guests, an order number) before a human ever looks at the chat.
- Marketers, who want a short quiz or a "yes or no" offer that answers differently depending on the reply.
- Support agents, who get chats that already hold the customer's answers, so they don't have to ask again.

## What it does

A bot can now hold a short conversation. An **Ask question** step sends a question and waits for the customer's reply, then keeps the answer under a name, like `name` or `guests`. Any later message can use that answer: "Thanks, Sam! A table for 4, coming up." A **Condition** step sends the conversation one way or another depending on an answer, for example whether it says "yes", contains "refund", or is a number bigger than 8. A **Parse** step finds a number, an email or a yes/no in what the customer wrote, so "we'll be 4 of us" counts as 4. A **Set variable** step keeps a value of the business's own choosing. A **variables panel** in the builder lists every answer the bot keeps and where it comes from, and puts one into a message with a click.

Because the bot can wait for an answer, it can also go back and ask again: "Sorry, I didn't catch a number. How many people?"

Before any of that, the builder gets a tidy-up behind the scenes, so the new steps have a clean place to go. Nothing about it changes on screen.

## User stories

- As a business owner, I want my bot to ask a question and wait for the answer so that it can collect details for me.
- As a business owner, I want to use the customer's answers in later messages so that the conversation feels personal.
- As a business owner, I want the bot to answer differently depending on what the customer said so that "yes" and "no" each get the right reply.
- As a business owner, I want the bot to understand "we're 4" as the number 4 so that customers can answer naturally.
- As a business owner, I want the bot to ask again when an answer doesn't make sense so that I get usable details.
- As a business owner, I want to see every answer my bot keeps in one place so that I can use them without remembering their names.
- As a business owner, I want switching a bot off to stop the conversations it's in the middle of so that nobody gets a half-finished chat from a bot I've stopped.
- As a support agent, I want the customer's questions and answers in the chat so that I don't ask the same thing twice.

## How it works for the user

1. In Welcome Bot, after the greeting, they drag in an **Ask question** step: "How many people is the table for?", and keep the answer as `guests`.
2. They add a **Parse** step that looks for a number in `guests`. It has two exits: **found** and **not found**.
3. From **not found**, they draw a line back to the question, through a Send message that says "Sorry, I didn't catch a number."
4. From **found**, they add a **Condition**: is `guests` more than 8? **Yes** goes to "For groups over 8, please call us." **No** goes to "Great, a table for {{vars.guests}}! See you soon."
5. The variables panel shows `guests`, set by the question and by Parse, and inserts it into the message with a click.
6. They publish. If a step uses an answer that nothing keeps, or a loop never waits for the customer, Hatch rings the step and says what to fix.
7. A customer writes "hi". The bot greets them and asks how many people. They write "we'll be 4 of us", and the bot answers "Great, a table for 4! See you soon." The inbox shows the whole conversation, with the bot's messages marked with the bird.
8. If the customer doesn't answer for a day, the bot stops waiting. Their next message starts fresh.

## Business value

- **For the customer's business:** the bot collects the details a person would spend the first few messages asking for, at any hour. Customers get answers that fit what they said, not a one-size message. The team picks up chats that already hold the answers.
- **For Hatch:** this turns the bot from an auto-reply into a real chatbot builder, which is what businesses compare us on. It's also the base for milestone 5: once the bot keeps answers, it can send them to the business's own systems.

## The fun part

- An Ask question card carries a small "waits for the reply" mark, so it's clear on the canvas where the bot pauses for the customer.
- The variables panel reads like a little collection: each answer the bot keeps, with where it comes from.
- Condition steps branch with two clear exits, yes and no, so the flow reads like a decision tree you can follow with a finger.

## How we'll know it works

- Someone builds the table-booking bot above, from an empty flow, in under ten minutes without help.
- A customer's answer shows up in the bot's next message within a couple of seconds.
- A loop that never waits for the customer can't be published.
- Turning a bot off ends the conversations it was in the middle of: the customer's next reply gets no bot answer.
- A conversation never gets two bot answers to one message, even when two messages arrive at once.

## Out of scope

- Buttons and lists, templates, handing a chat to a person, and waiting a set time: 011.
- Answers kept on the contact for later conversations (a customer's saved name or favourite order). In 010 answers belong to one conversation with the bot.
- Dates in Parse (formats vary too much for a first version), and maths on answers (adding up, counting).
- Conditions with several rules in one step ("guests more than 8 and the day is Saturday"). Chain two Condition steps instead.
- Sending answers to the business's own systems: milestone 5.
- Reports on what customers answered.
- A word that gets a customer out of a question ("STOP", "cancel"). While the bot waits, the next message is the answer, even if it's another bot's keyword; after a day it stops waiting.

## As built

Everything above shipped as planned, with two refinements:

- **Parse's yes/no:** "not" doesn't count as a no. A "not" before a yes or no word means the answer isn't clear, so "not sure" goes along **not found** and the bot can ask again. The rules for each kind are listed in the step's settings.
- **Parse's numbers:** "1,200" is 1200 and "2.5" is two and a half. What it finds is kept as a plain number, so a Condition can compare it.

## Demo

Two minutes, on staging, with the Meta simulator's pretend phone next to the builder. Table Bot (keyword `table`) is already built there; to build it live, start from step 1.

1. **Flows → Hatch a new bot,** "Table Bot". Give the trigger the keyword `table`.
2. **Ask question** "How many people is the table for?", kept as `guests`. Point out the hourglass mark: the bot waits here.
3. **Parse:** read `guests`, look for a number, keep it as `guests`. Show the rules it lists and its two exits, found and not found.
4. **Condition** on found: `guests` is more than 8. Yes → "For groups over 8, please call us." No → type "Great, a table for ", click `guests` in the variables panel, then type "! See you soon."
5. **Not found** → "Sorry, I didn't catch a number." → a line back to the question. Show the variables panel: `guests`, set by the question and by Parse.
6. **Publish.** The bird hatches.
7. **On the pretend phone:** `table` → "we'll be 4 of us" → "Great, a table for 4! See you soon." Then `table` → "lots" → "Sorry, I didn't catch a number." and the question again → "12" → "For groups over 8, please call us."
8. **Inbox:** the whole conversation, with the bot's messages marked with the bird.

Optional: draw the sorry message's line straight back to Parse instead, and publish. Hatch refuses and rings the step: that loop never waits for the customer.

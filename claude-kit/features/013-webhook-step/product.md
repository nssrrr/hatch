# 013 Webhook step

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

A bot built in Hatch can talk to customers, ask questions and remember the answers, but everything it learns stays inside Hatch. A bakery's bot that takes a pre-order can't put it into the bakery's order system. A shop's bot that's asked "where's my order?" can't look the order up. So the team still copies details from chats into their own tools by hand, and the bot can only give answers that never change.

## Who it's for

- Business owners and the person who builds their bots, who want the bot connected to the tools they already use (an order system, a CRM, a booking tool, a spreadsheet through an automation service).
- Developers or agencies working for a business, who are given a web address to receive the bot's data.

## What it does

A new bot step, **Webhook**, sends what the bot knows at that point (who the customer is, and the answers it has collected) to an address of the business's choosing, on their own systems. If the business's system answers, the bot can keep parts of the answer, such as an order's status, and use them in its next messages. When the call works, the bot goes one way; when it doesn't (the system is down, or says no), it goes another, so the customer is never left hanging.

## User stories

- As a business owner, I want my bot to send each pre-order to my order system so that nobody has to copy it from the chat.
- As a business owner, I want my bot to look up a customer's order and tell them its status so that customers get an answer at any hour.
- As a bot builder, I want a separate path for when my system doesn't answer so that the bot can apologise or hand the chat to a person instead of going quiet.
- As a developer for a business, I want every call to carry the same clear data, and a way to check it really came from Hatch, so that I can trust what my system receives.

## How it works for the user

1. In the flow builder, they drag a **Webhook** step in after the questions their bot asks, and paste their system's address (it must start with `https://`).
2. They connect its two exits: **worked** to the next message, **didn't work** to an apology or a Hand over.
3. Optionally, under **Save from the answer**, they name up to 10 parts of the answer to keep: `order.status` as `status`. The names show on the step's card and in the variables panel, so later messages can say "Your order is {{vars.status}}".
4. They publish. When a customer reaches that step, the bot sends their name, number and answers to the address, waits 10 seconds at most for the answer, and carries on down the right path. Messages from the customer during those seconds are ignored, as during a Delay.
5. On the business's side, each call carries a signature they can check with the secret under **Settings › Webhook signing secret**, so they know it came from their Hatch workspace. The secret stays hidden until they press Show, Copy puts it on the clipboard, and Rotate makes a new one after warning that their system will refuse calls until it has it.

## Business value

- **For the customer's business:** the bot stops being a separate island. Orders, leads and bookings land in their own systems as they happen, and the bot can answer questions only their systems know. That's hours of copying saved and answers that are actually useful.
- **For Hatch:** this is what makes Hatch a platform rather than a chat tool. Once a business's order system depends on its Hatch bot, it stays. It's also the base for ready-made connections later (spreadsheets, CRMs) and a strong upsell for business plans.

## The fun part

- The Webhook step has its own colour and a small "plug" icon, says which system it calls ("Calls example.com"), shows the values it keeps as chips, and its two exits are clearly marked worked and didn't work.
- In the simulator, a "Your systems" panel shows each call arriving, like a pretend business system, which makes it easy to show in a demo.
- Later, "first connected system" fits the badges in CLAUDE.md's gamification list (milestone 6).

## How we'll know it works

- A published bot with a Webhook step delivers every customer's data to the business's address, with the same shape every time.
- A slow or broken system never leaves the customer without an answer: the bot takes the Didn't work path within seconds.
- A business can keep a value from the answer and see it in the bot's next message.
- No bot can be pointed at Hatch's own internal systems or at a private network address.

## Out of scope

- Choosing the method (only sending, never fetching with GET), adding custom headers or writing your own body. The bot always sends the same clear data.
- Putting the customer's answers into the address itself (`…/orders/{{vars.order}}`).
- Calls that keep trying again later. A call that fails goes down Didn't work straight away.
- A history of every call in Hatch (run history comes with a later feature).
- Ready-made connections to specific tools (Google Sheets, HubSpot). Those can be built on this later.
- A step that reads or writes the business's own database. It was dropped from Hatch: the business puts an API in front of its database and the Webhook step calls it.

## Demo

How to show this feature in two minutes, on staging with the Meta simulator. Before you start: the simulator's Sunny Side Bakery is connected in Hatch's Settings (after any simulator restart, connect it again), its answer in "Your systems" is `{"order": {"status": "ready for pick up at 9"}}`, and the pretend customer is one the team hasn't taken over.

1. **The step (30 s).** Open the Preorder Bot in the builder. Point at the Webhook step: the plug, "Calls sim.62-83-135-66…", the "status" chip, and its two exits, worked to "Got it, {{vars.name}}! Your pre-order is {{vars.status}}." and didn't work to the apology. Click it to show the address and the "Save from the answer" row `order.status` → `status`.
2. **It works (30 s).** On the simulator's phone, as Maya Chen, write "preorder", then "Maya". The bot answers "Got it, Maya! Your pre-order is ready for pick up at 9." In "Your systems", open the call: the headers, Maya's name and number, `variables.name`, and **Signature ✓**.
3. **It fails gracefully (30 s).** Set Sunny Side Bakery's answer to wait 20 seconds and save. Order again: about 10 seconds after the name, the bot apologises instead of going quiet. Set the wait back to 0.
4. **It's signed (30 s).** In Hatch's Settings, show the Webhook signing secret card: hidden, Copy, Rotate with its warning. Rotate it and order again: the call shows **Signature ✗**. Copy the new secret, paste it into the simulator's secret field, save, order again: **Signature ✓**.

# 011 Send template and choices

> **Status:** done · Technical side: [technical.md](technical.md)

## The problem

A bot can talk and ask questions today, but only in plain text. Customers have to type every answer, and a bot can't send the business's approved templates: the polished, Meta-approved messages with a title, a footer and buttons. Typing answers is slow on a phone, and typos break the bot ("yse" isn't "yes"). Businesses already have templates they paid attention to, and they want their bots to use them.

## Who it's for

Business owners and marketers who build bots, and the customers who chat with them.

## What it does

Three new steps for the flow builder:

- **Send template:** the bot sends one of the business's approved templates, with its blanks filled in from what the bot knows (the customer's name, an order number they typed). If the template has quick-reply buttons, the bot can wait for the tap and go a different way for each button.
- **Buttons:** the bot asks something with up to three buttons under it ("Pick up", "Delivery", "Talk to us"). The customer taps one, and the bot follows that button's path.
- **List:** like Buttons, but for up to ten choices, shown as a menu the customer opens ("See the menu" → Croissant, Sourdough, Cinnamon roll…).

If the customer types instead of tapping, the bot follows an "other" path. Whatever was tapped or typed can be kept under a name and used in later messages ("Rye it is, Robin").

## User stories

- As a business owner, I want my bot to send my approved "order ready" template with the customer's name and order number, so it looks as polished as when my team sends it.
- As a business owner, I want my bot to give customers buttons to tap, so they answer in one tap and never mistype.
- As a marketer, I want a menu of up to ten options, so customers can pick a product without me listing them in a long message.
- As a business owner, I want the bot to go a different way depending on which button was tapped, so each answer leads somewhere useful.
- As a support agent, I want to see in the inbox exactly what the bot sent, buttons included, and what the customer tapped, so I can pick up the conversation with the full picture.

## How it works for the user

1. In the flow builder, they drag **Send template**, **Buttons** or **List** onto the canvas.
2. **Send template:** they pick one of their approved templates. Hatch shows a field for each blank, and they can fill it with fixed text or with something the bot knows, from the variables panel. A preview shows the message as the customer will see it. If the template has quick replies, they can turn on "Wait for a tap", and the card grows one output per button.
3. **Buttons / List:** they write the question and the choices. Each choice gets its own output on the card, named by its title, plus "other" for a typed answer. A List also gets the label of the button that opens it and an optional line under each choice. They connect each one to what should happen next.
4. They publish. Hatch checks that everything is filled in (every blank, every choice), that nothing is too long for WhatsApp, and that every `{{…}}` is something Hatch can fill in. A step that needs fixing turns red with the reason.
5. A customer chats with the bot and taps a choice. The bot follows that path, and the inbox shows the bot's message with its buttons and the customer's answer marked "Tapped a choice" or "Quick reply".

## Business value

- Customers answer faster and more reliably, so more chats get to the end of the bot (an order, a booking, a lead).
- Businesses reuse the templates they already have approved, so their bot looks consistent with the rest of their WhatsApp.
- Buttons and menus make Hatch bots feel like real apps inside WhatsApp, which is a strong reason to pick Hatch and to keep building more bots (retention).

## The fun part

The cards in the builder fan out into one path per choice, each named by what the customer sees, so a bot with buttons visibly branches like a little tree. Publishing still ends with the bird hatching. Later ideas, not built: a badge ("First buttons bot") and the bird in empty states of the new steps.

## How we'll know it works

- Bots with buttons or lists finish more often than text-only bots (target: a clear lift in completed runs).
- How many published bots use at least one of the new steps.
- Few runs end because a template couldn't be sent (a blank came out empty, or the template was paused).

## Out of scope

- Hand over to a human and Delay: planned next, in their own feature (012).
- Templates with an image, video or document at the top (as in 008), and buttons that open a link or call a number from a bot step.
- More than one section in a list, and choices the bot builds on the fly (from a webhook or database, milestone 5).
- Sending a template to customers who haven't written in (broadcasts).

## Demo

On staging (`https://62-83-135-66.sslip.io`), with the Meta simulator's phone (`https://sim.62-83-135-66.sslip.io`) open next to it as Robin Fields, writing to Sunny Side Bakery. Pickup Bot, Bread Bot and Collect Bot are already live there. About two minutes:

1. **The builder.** Open Flows → **Collect Bot**. Click the Send template step: the approved `order_ready` template, a field per blank (the customer's name, an order number) and the preview. "Wait for a tap" is on, so the card has one output per quick reply, On my way and Need more time, plus other.
2. **A template that waits.** On the phone, send "collect". The template arrives filled in ("Hi Robin Fields, your order #3002 is ready…") with its two buttons. Tap **Need more time** → "No rush, we'll keep it until 6."
3. **Buttons.** Send "pickup" → "Pick up or delivery, Robin Fields?" with two buttons. Tap **Delivery** → "Delivery it is, Robin Fields. We'll bring it round."
4. **A list.** Send "bread" → "Hi Robin Fields, which bread would you like?" with "☰ See the breads": Sourdough (with its line, "Our house loaf, baked daily") and Rye. Tap **Sourdough** → "Sourdough it is, Robin Fields. We'll have it ready at 9."
5. **Typing instead.** Send "bread" again and type "whatever is fresh" → "Please pick a bread from the list.": the other path.
6. **The inbox.** Open Inbox → Robin Fields: the bot's template, buttons and list choices under its bubbles, and Robin's taps marked "Tapped a choice" / "Quick reply".
7. **The safety net (optional).** Open **Typo Bot** and press Publish: the step turns red with "{{bread}} would go out as typed. To use the kept value, write {{vars.bread}}."

On a real WhatsApp number the list opens as a menu behind its button. The simulator's phone shows the rows straight away.

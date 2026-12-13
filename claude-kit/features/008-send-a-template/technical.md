# 008 Send a template: technical

> **Status:** done · **Services:** inbox-service, whatsapp-connector, shared-events, frontend, meta-simulator · **Started:** 2026-12-10 · **Done:** 2026-12-12
> Business side: [product.md](product.md)

## Summary

An agent sends an approved template from a chat in the inbox. The browser posts the template's name, language and the values for its variables to inbox-service, which stores the message (type `template`, the filled-in body as its text) and publishes `message.send` with a new `template` field. whatsapp-connector checks the template against its synced copy (it exists for the number's business account, it's APPROVED, every variable has a value), builds Meta's `type: template` request and sends it, skipping the 24-hour check that free-form text gets. Ticks come back through `message.sent` and `message.status` as for any reply. The simulator learns to receive templates on its pretend phone and to tap their quick-reply buttons, and the connector turns a tapped button into a customer message, so the reply reopens the window. This completes milestone 3.

## Plan

### Approach

**From the browser to Meta:**

1. The composer gets a **Send a template** button, always there and front and centre when the window is closed. It opens a picker with the workspace's templates (`GET /api/templates`, 007's endpoint), narrowed to the conversation's business account (the number's WABA, from `GET /api/whatsapp/accounts`) and to APPROVED ones. Templates with a media header are listed but disabled.
2. Picking one shows a field per variable (header `{{1}}`, body `{{1}}`…`{{n}}`), with Meta's example as the placeholder, and the 007 preview filled with what's typed so far. Send is disabled until every field has a value.
3. `POST /api/inbox/conversations/{id}/templates` with `{ id, name, language, headerValues, bodyValues, text }`. `text` is the filled-in body, for the chat to show. inbox-service checks the values aren't blank, stores the message (`type: template`, `text`, `template_name`, `template_language`, SENDING, `sender: AGENT`), moves `last_message_at`, and publishes `message.send` with `type: "template"` and `template`. No window check: that's the point.
4. whatsapp-connector's `OutgoingMessageService` branches on `type`. For a template it skips `ReplyWindows`, loads the template by business account, name and language (through `@TenantId`), refuses one that's missing, not APPROVED or has the wrong number of values, with `message.status` FAILED and a reason the agent can act on, and calls `MetaGraphClient.sendTemplate`. The rest (dedupe, retries, `message.sent`, refusals) is the same code as text.
5. Meta's statuses move the ticks as before.

**Back from the customer:**

6. A tapped quick reply comes to the webhook as `type: button` with `button.text` (and `button.payload`). The connector publishes it as `message.received` with the button's text as `text`, so the inbox shows it and `reply_windows` moves forward like any incoming message. The flow engine sees it as text too, so a keyword trigger matches a button as it would a typed word. (011's interactive buttons will arrive as `type: interactive`, a different shape.)

**Why the browser sends `text`:** inbox-service doesn't have templates (the connector owns them, CLAUDE.md), and calling the connector over REST just to render a preview couples two services for a display string. The browser already has the template and fills it in for the preview, so it sends the result. It's only what the chat shows: what WhatsApp sends is built by the connector from the stored template and the values, and the connector refuses anything that doesn't fit. A tampered `text` can only mislead the workspace's own inbox.

**Alternatives rejected:**

- inbox-service asks the connector to render or validate before storing: a synchronous dependency on the send path for no safety gain, since the connector validates anyway.
- A separate `template.send` event: `message.send` already carries dedupe, ticks and failures; a new field keeps all of that (adding a field is allowed, shared-events conventions).
- Templates copied into inbox-service: two copies of Meta's data to keep in sync.
- Treating a sent template as reopening the window: Meta doesn't. Only the customer's message does, so the window rule stays in one place.

### Changes per service

| Service | Change |
|---|---|
| shared-events | `MessageSend` gains `template`: `MessageSend.Template(name, language, headerValues, bodyValues)`, null for text. |
| inbox-service | `POST /api/inbox/conversations/{id}/templates`; `messages.template_name` and `template_language`; the message list returns them. `ReplyService` (or a sibling `TemplateSendService`) stores and publishes. |
| whatsapp-connector | `OutgoingMessageService` sends `type: template` without the window check; `Templates` lookup by number's WABA, name, language; `MetaGraphClient.sendTemplate`; webhook maps `button` messages to text. |
| frontend | Composer's Send a template button; `TemplatePicker` (list, variable fields, live preview); chat bubble for a template message (header, footer and buttons from the synced template when it's still there, body otherwise). Reuses 007's `TemplatePreview` and `template-display.ts`, with typed values in place of examples. |
| meta-simulator | Accepts `type: template` for an APPROVED template of that business with the right parameter count, refusing like Meta otherwise; shows it on the pretend phone with its buttons; tapping a quick reply sends a `button` message webhook. |
| flow-engine | Only the `MessageSend` constructor call gets `null` for `template`. |

### Data

- inbox-service `V6__message_template.sql`: `messages.template_name` and `template_language`, both nullable. Small, additive.
- whatsapp-connector: none. `templates` (V7) and `whatsapp_accounts` have what the lookup needs.

### Events and APIs

- `message.send`: new field `template` (`name`, `language`, `headerValues`, `bodyValues`), `type` is `"template"` when set. inbox-service publishes it; the connector sends it; inbox-service's `message.send` listener still ignores `AGENT` messages. Update `shared-events.md` when it lands.
- `message.received`: no new field; `type` can now be `button`, with the button's text in `text`.
- `POST /api/inbox/conversations/{id}/templates` `{ id, name, language, headerValues, bodyValues, text }`: 201 with the message (also for a retry with the same ID); 400 for a blank value or missing name; 404 for another workspace's conversation. Never 409.
- `GET /api/inbox/conversations/{id}/messages`: each message gains `templateName` and `templateLanguage`.

### Slices

1. [x] **hello_world to a closed chat.** Done 2026-12-11, checked on staging; the variable fields came with it (see Implementation notes). The whole path for a template without variables: the event field, the connector's template branch and lookup, the simulator's template receive, the inbox endpoint and column, and the composer's picker (pick, preview, send). Check: on staging, a chat whose window has closed sends Sunny Side's `hello_world`; it lands on the simulator's phone and the chat shows it with ticks up to read.
2. [x] **Variables.** Built in slice 1; done 2026-12-11, `order_ready` en_US and es checked on staging and on the simulator's phone. A field per variable, the preview filling in as you type, Send disabled until all are filled; the connector refuses a wrong count; media-header templates disabled in the picker. Check: `order_ready` (en_US and es) with "Sam" and "#2001" reads right on the phone.
3. [x] **The customer answers.** Done 2026-12-11, checked on staging. The simulator's phone shows the template's quick-reply buttons and can tap one; the connector maps `button` to text; the chat bubble shows a template's header, footer and buttons. Check: tapping "On my way" shows up as the customer's reply and the composer is open again.
4. [x] **Real Meta.** Checked 2026-12-12: Meta accepted the send, then failed it because the business account is locked (Testing). With staging pointed back at Meta, send `hello_world` to the verified test recipient. Needs the user, and may be blocked until the business is verified (see Risks). Put off by the user on 2026-12-11, to be done in the same sitting as 007's real-Meta check (one switch of staging to Meta and back).

### Assumptions

- Only APPROVED templates can be sent; PAUSED, DISABLED, PENDING and REJECTED are refused by the connector and hidden from the picker.
- Text headers can have one variable, bodies many; URL buttons with a variable suffix and media headers aren't sendable yet (product.md, Out of scope).
- Templates can be sent while the window is open too; the composer just leads with text then.
- The template message's chat bubble reads header, footer and buttons from the synced template at display time. If the template was deleted since, it shows the body alone. Good enough; no snapshot column.
- The values are free text the agent types. Filling them from the contact (name) or from flow variables comes with 011's Send template step.

### Risks

- **Real Meta may refuse to deliver:** since 2026-12-10 the test business account is restricted until business verification (009, Problems faced; connector knowledge, Gotchas). Meta may accept the send and fail it in the status webhook. Slice 4 may have to wait on that, like 007's real-Meta check.
- **Meta's template request shape:** `components[].parameters[]` per header and body, language as `{ code }`. Wrong nesting is a 400 with a vague message. The simulator follows Meta's documented sample; slice 4 is the real check.
- **Button message shape:** Meta's `button` message (`button.text`, `button.payload`) differs from 011's `interactive.button_reply`. Keep the two apart.
- **One message type in three places:** the inbox, the connector and the simulator each learn `template`. Each slice has to deploy and check all three together.

## Implementation notes

### Slice 1: hello_world to a closed chat (2026-12-10)

Slice 1 also took the variable fields from slice 2: the picker, the connector's count check and the simulator's were each a few lines more, and a picker that can't fill in `order_ready` would have been throwaway UI. Slice 2 is left with its staging check.

- **shared-events:** `MessageSend` gained `template` (`MessageSend.Template(name, language, headerValues, bodyValues)`), null for text. The three places that build a `MessageSend` (flow-engine's `OutgoingMessages`, inbox's `ReplyService`, two tests) pass `null`.
- **whatsapp-connector:**
  - `OutgoingMessageService` skips the window check when `template` is set; `sendToMeta` branches: text as before, a template is checked first, then sent with `MetaGraphClient.sendTemplate`. The retries, `message.sent` and refusals are the same code.
  - `SendableTemplates.check` (template package): the number's business account (`BusinessAccounts`, new, through `@TenantId`), the template by account, name and language (`TemplateRepository.findByWabaIdAndNameAndLanguage`), APPROVED, a text header if any, and as many non-blank values as the header and body have distinct `{{n}}`. Each refusal is a `TemplateNotSendableException` whose message becomes the `message.status` FAILED reason, e.g. “The template “order_ready” needs 1 value for its header, and got 0.”
  - `MetaTemplateMessage` (meta package): Meta's `template` object; `components` left out when there are no values (`@JsonInclude(NON_EMPTY)`).
- **meta-simulator:** `OutgoingMessage` takes `type: template`; `TemplateSend.textOf` checks it like Meta (132001 missing or not approved, 132015 paused, 132016 disabled, 132000 wrong parameter count) and fills header, body and footer in as text for the phone. `ChatMessage.template` marks it, and `Phone` delivers a template whatever the window.
- **inbox-service:** `POST /api/inbox/conversations/{id}/templates` → `TemplateSendService` (stores `Message.template(...)`, which is a reply with `type: template`, `template_name` and `template_language`, then publishes). `V6__message_template.sql`. `MessageDto` gained `templateName` and `templateLanguage`. Sent, delivered, read and failed move it through `ReplyService` as for a reply.
- **frontend:**
  - `TemplatePicker` (inbox): approved templates of the chat number's business account (via `/api/templates` and `/api/whatsapp/accounts`), media headers disabled (“Needs a file, coming later”), then a field per variable with Meta's example as the placeholder, the 007 `TemplatePreview` showing the typed values, and Send disabled until all are filled.
  - `ChatView` swaps the composer for the picker (`picking`, a `linkedSignal` that resets when another chat opens). The composer has a template button next to the reply box, and a “Send a template” button in the closed-window notice.
  - `InboxPage.sendTemplate` shows the message straight away as sending, like a reply.
  - `template-display.ts`: `variableCount`, `filledIn`; `headerParts` and `TemplatePreview` take values instead of examples; an empty value shows as `{{n}}`. `isSupported` counts `template` as shown text.

### Slice 3: the customer answers (2026-12-11)

- **meta-simulator:** a template's `ChatMessage` keeps its quick replies (`TemplateSend.quickRepliesOf`, QUICK_REPLY buttons only), and the phone page shows them under the bubble. Tapping one posts `/sim/api/quick-replies` (`QuickReplyTap`: the template's wamid, the customer's name, the button's text); `Phone.tap` refuses a button the message doesn't have and sends Meta's `button` message: `button: { text, payload }` (payload = text, as Meta does when the business set none) and `context: { from, id }` naming the template.
- **whatsapp-connector:** `MetaWebhook.Message` reads `button`; a `button` message goes out as `message.received` with type `button` and the button's text as `text`. The reply window opens as for any customer message. No event change.
- **flow-engine:** `IncomingMessages` reads `text` and `button` alike, so a tapped quick reply can match a keyword or answer an Ask question.
- **inbox-service:** nothing: it already stores any incoming type with its text, and any customer message reopens the window.
- **frontend:**
  - `InboxPage` loads the templates and connected accounts once, and gives the chat the templates of its number's business account. The picker takes them as an input instead of loading them itself.
  - `ChatBubble` takes the sent message's template (matched by name and language): a text header without variables in bold, a media header as a label, the footer small, and the buttons under it with the 007 icons. A header with variables shows nothing: its values aren't stored. A template that's no longer synced shows its body only.
  - A `button` message shows as text, with “↩ Quick reply” above it. `isSupported` counts `button`.

## Problems faced

### 2026-12-11: Connector tests all failed with "Previous attempts to find a Docker environment failed"
**Problem:** the first run of slice 3's tests had 66 of 72 connector tests erroring on context load.
**Why:** Docker Desktop wasn't running (it hadn't been started since the last reboot); Testcontainers gives up after the first try. Not a code problem.
**What we did:** started Docker Desktop and ran them again: all green.

### 2026-12-10: The simulator's copy command stopped on a deleted file
**Problem:** updating the simulator on the server, tar printed “Cannot stat: LiveFlow.java” and exited with an error.
**Why:** `git ls-files --cached` lists files that are tracked but deleted in the working tree, like 010's renamed `LiveFlow.java`, still uncommitted. tar skips them and goes on, so the copy was complete; only the exit status was wrong.
**What we did:** checked the new code was on the server, and made the README's command drop files that don't exist (`while read -r f; do [ -e "$f" ] && echo "$f"; done`).

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

## Bugs fixed

None found in this feature. 007's refused-account sync bug (007, Bugs fixed, 2026-12-12) was found during this feature's real-Meta check.

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

## Testing

- **Slice 1:** whatsapp-connector 71 (65 + 6 in `OutgoingMessageTests`: an approved template to a customer whose window closed, header and body values in order, refused when paused, missing from the account, a value short, or with an image header). meta-simulator 43 (+4 in `GraphApiTests`: a template filled in for a customer who never wrote, not approved, a language it doesn't have, a parameter short). inbox-service 46 (+6 in `TemplateSendTests`: sent after the window closed, shown as sending with its text and name, posted twice sent once, an empty variable, another workspace's chat, marked sent). flow-engine 66, unchanged. Frontend 190 (+6 `template-picker.spec.ts`, +1 `inbox-page.spec.ts` for the whole send from a closed chat, +4 `template-display.spec.ts`). `ng build` clean; the principles checker found nothing in the 58 files.

- **Slice 3:** meta-simulator 45 (+2 in `CustomerMessageTests`: a tapped quick reply goes to Hatch as Meta's `button` message with its context, a button the template doesn't have is refused). whatsapp-connector 72 (+1 in `IncomingMessageTests`: a tapped quick reply is passed on with its text and opens the window). flow-engine 67 (+1 in `BotAnswersTests`: a quick reply matches a keyword like typed text). inbox-service 46, unchanged. Frontend 193: `inbox-page.spec.ts` +3 (only the chat number's business's templates, a sent template with header, footer and buttons, a tapped quick reply labelled), and the picker's business filter moved there from `template-picker.spec.ts`. `ng build` clean; the principles checker found nothing in 73 files.
- **Slice 1 by hand on staging** (2026-12-11, Brave, simulator number): Lina Haddad's chat, closed since 5 December, showed the closed-window notice with “Send a template”. The picker listed `hello_world`, `order_ready` en_US and `order_ready` es (the bakery's approved ones). `hello_world` previewed with its header and footer and sent; `order_ready` showed a field per variable with Robin and #1042 as placeholders, the chips filled in with Lina and #2001 as typed, and Send stayed disabled until both were filled. Both appeared straight away as sending, the chat moved to the top, and within seconds both showed delivered ticks. In the inbox database both are `type template`, with their name and language, DELIVERED; the connector logged `Sent message … as wamid…` for each and nothing else.
  - Not seen by hand: the messages on the simulator's phone, and read ticks. The simulator page asked for its password again, which Claude can't enter.
  - The chat bubble shows the filled-in body only; header, footer and buttons are slice 3.
- **Slices 2 and 3 by hand on staging** (2026-12-11, Brave, simulator number, after the deploy and a simulator restart; the user signed in to both and reconnected Sunny Side):
  - The earlier `hello_world` and `order_ready` in Lina's chat now showed in full: bold header, body, small footer, and “On my way” / “Need more time” under `order_ready`.
  - `order_ready` es with Lina and #2002 went out and read “Hola Lina, tu pedido #2002 está listo para recoger en Sunny Side Bakery. ¡Hasta pronto!”. Its bubble is body only, like its preview: that template has no header, footer or buttons.
  - `order_ready` en_US with #2003, then on the simulator's phone as Lina: both templates filled in, header and footer included, ticks turned read in Hatch once the chat was open, and the two quick replies under the English one.
  - Tapping “On my way” showed “✓ delivered to Hatch” on the phone. In Hatch, Lina's chat went to the top with “On my way”, the bubble said “↩ Quick reply”, the closed-window notice was gone and the reply box was open with “Reply window: 24 hours left”.
  - In the inbox database: both templates READ, the tap stored as `INCOMING` `button` “On my way”. flow-engine logged that it starts no flow (no bot has that keyword), so it read the tap rather than dropping it. No warnings or errors in the connector or engine.
- **Slice 4 against real Meta** (2026-12-12, with 007's real-Meta check). Staging was pointed at real Meta for it (in `~/hatch/.env`, Meta's `META_APP_SECRET` active and the simulator's two lines commented out; the previous file is `.env.before-meta-check-2`), then back to the simulator the same way (`.env.before-back-to-simulator-2`; the file ended byte-for-byte as before). The test number +1 555-167-6622 was connected again in Settings with a fresh token: the first try got Meta's "Session has expired" for the old one.
  - Ahmad's chat on the test number, closed since 2026-12-10, showed the closed-window card. The picker listed only the test account's templates. `hello_world`'s preview was Meta's text, and Send template sent it.
  - Meta accepted the request and returned a wamid 2.9 s later (12:34:45): the template message's shape (name, `language.code`, no components for a template without variables) is right for real Meta. The chat became the team's, as a template send does since 012, and was handed back afterwards.
  - Meta's status webhook 9 s later said FAILED: "Business account has been locked." The inbox showed the bubble with the warning tick and "Not sent: Business account has been locked." So the phone never got it, for the reason 009's real-Meta check found (the test business account is restricted until business verification), outside Hatch.
  - Not checked against real Meta: a template with variables, and a customer tapping a quick reply. Both need delivery, so they wait for the business to be verified (Follow-ups).

- **Since 012, a template sent from the inbox takes the chat over** for the team (decisions.md, 2026-12-12, replying takes over). `TemplateSendService` does it like `ReplyService`; 012's `HandoverTests` cover it.
- **Closing (2026-12-12):** the principles review and its fixes are in 007's Testing. inbox-service 59 (+1 `HandoverTests.takesOverAChatTheBotsHaveWhenAnAgentSendsATemplate`: the review of the docs found a template send taking over had no test), whatsapp-connector 83, meta-simulator 49, frontend 240, all passing; flow-engine 86 from 012's close-out the same day, with no change since.

## Decisions

- [2026-12-10: To send a template, the browser sends the text the chat shows; the connector builds what WhatsApp gets](../../decisions.md)
- [2026-12-10: message.send says who wrote the message](../../decisions.md) (a template from the inbox is sent as `AGENT`)

## Follow-ups

- Once Meta unlocks the business account (business verification): send `hello_world` again and see it on the phone, then a template with variables and a quick-reply tap from the phone.

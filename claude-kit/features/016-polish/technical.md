# 016 Polish: technical

> **Status:** in progress · **Services:** frontend, inbox-service · **Started:** 2026-12-13 · **Done:** –
> Business side: [product.md](product.md)

## Summary

The rest of milestone 6. Six small fixes from earlier features' follow-ups, plus two items the user asked for:

1. One shared button style.
2. A gap under the team banner in a chat.
3. Paged chat history: a chat opens with its newest messages, and scrolling up loads older ones.
4. The dashboard's first run folded into the checklist.
5. Two fixes in the builder: where new steps land, and how wide the choice cards are.
6. A wider inbox and the workspace switcher on phones.

Only the paging touches the backend: one endpoint in inbox-service gets two optional query parameters.

## Plan

### Approach

**Buttons.** Add `.button` with `.primary`, `.secondary` and `.quiet` variants to `styles.scss`, using the existing tokens (yolk for primary, `--radius-control`, `--surface-sunken` for secondary). Then replace each page's own copy (`button-secondary` and friends in settings, templates, flows, inbox, dashboard) with the shared classes, one page at a time.
- Rejected: an Angular `<hatch-button>` component. It wraps a native button for no gain and makes attributes like `type` and `disabled` awkward to pass through.

**Team banner.** `.handover` in `chat-view.scss` has `margin: 12px 20px 0`, so it sits flush against the messages' grey area. Make the banner part of the header band: it keeps its own padding and gets a bottom margin, so the messages start below a clear gap.

**Paging a chat** (inbox-service, frontend):
- `GET /api/inbox/conversations/{id}/messages` gets optional `before=<messageId>` and `limit` (default 50, max 100).
  - It returns the `limit` newest messages older than `before`, still oldest first, so a call with no parameters keeps working for anything else that uses it.
- Keyset paging on `(sent_at, stored_at, id)`, the order we already use (decisions.md, 2026-12-06). The existing index `messages_conversation_order (conversation_id, sent_at, stored_at)` covers it, so there's no migration.
- The frontend asks for one more than it shows: if `limit` messages came back, there may be older ones.
- The browser keeps `older` (pages loaded by scrolling up) apart from `newest` (the `httpResource` that live updates reload) and shows them merged by ID.
  - A live update only reloads the newest page, so a chat with 2,000 messages never refetches them all.
- Scrolling near the top loads the next page, through an `IntersectionObserver` on a sentinel above the first message. After the prepend, the scroll position is restored from the height difference, so the chat doesn't jump.
- Rejected: offset paging (`page=3`). New messages arriving between pages shift the offsets and duplicate or skip messages.
- Rejected: a "Load older messages" button. The user asked for loading on scroll.

**Dashboard first run.** A workspace with no feed items currently shows "Your nest is quiet", with Connect a number and Hatch a new bot, next to the checklist, which says the same.
- While the checklist isn't done and the feed is empty, show the checklist in the main column with the bird and a welcome line, and drop the separate empty state.
- Once there's activity, the layout stays as 015 left it.

**Builder.**
- New steps: `FlowCanvas.visibleCentre()` only spreads new steps from each other (`nodes.length % 5 * 24`). Change it to start at the centre and step down and to the right until the spot doesn't overlap an existing card's box. The overlap test is a pure function in `flow-graph.ts`, so it's tested.
- Choice cards: Buttons, List and a waiting Send template keep room on their right for port labels, which squeezes the message (011, Follow-ups). Give these types a wider card through `nodeWidth(node)` in `flow-graph.ts`. `outputAnchor`, the card's CSS width and the lines all read it.

**Inbox width and phone switcher.**
- The shell caps content at 1040px. Let the inbox page opt out, so the chat list and chat use the full width on big screens. Other pages keep the cap, since forms and the feed read better narrow.
- The workspace switcher is hidden under 760px (002, Follow-ups). Show it in the phone top bar's account menu.

### Changes per service

| Service | Change |
|---|---|
| inbox-service | `before` and `limit` on the messages endpoint; a keyset query in `MessageRepository`. |
| frontend | `styles.scss` buttons and each page's switch to them; `chat-view` banner gap and paging; `InboxService.messages` and `olderMessages`; `InboxPage` merging pages; dashboard first run; `flow-graph.ts` `nodeWidth` and free-spot placement; shell width opt-out; workspace switcher on phones. |

### Data

No changes. The paging query uses the existing `messages_conversation_order` index.

### Events and APIs

- `GET /api/inbox/conversations/{id}/messages?before=<messageId>&limit=<n>`.
  - Both parameters are optional.
  - 400 for a `limit` outside 1–100. 404 for a `before` that isn't a message of this conversation (or of this workspace).
- No event changes.

### Slices

1. [x] **Buttons and the banner gap.** (2026-12-13) The shared `.button` styles, every page switched to them, and the gap under the team banner. Visible on every page.
2. [x] **Paged chat history.** (2026-12-13)
   - Backend: `before` and `limit`, with tests for the order, a tie on `sent_at`, another workspace's `before`, and the default.
   - Frontend: newest page plus older pages, load on scroll, scroll position kept, live updates reloading only the newest page.
   - Checked on staging with a chat over 50 messages (the simulator's phone can make one).
3. [ ] **Dashboard first run.** The checklist with the bird in place of the empty state for a new workspace. Checked with a second, empty workspace on staging.
4. [ ] **Builder cards.** New steps land in free space, and choice steps get a wider card with the lines still meeting their dots.
5. [ ] **Wider inbox and phone switcher.**
6. [x] **Collapsible sidebar.** (2026-12-13, added on request) A toggle folds the rail to icons; the flow builder opens with it folded.

### Risks

- **Paging and live updates.** A message that arrives while older pages are loading, or a reply still pending, must not appear twice or vanish. Merging by ID and keeping pending replies at the end, as today, should hold; the tests need to cover it.
- **Scroll restore.** Prepending content in a scrolled list is fiddly across browsers. If restoring from the height difference flickers, CSS `overflow-anchor` may do it alone.
- **Wider choice cards** touch the line geometry that a spec pins (frontend.md, Gotchas). Change `NODE_WIDTH`, `outputAnchor` and the card's CSS together.
- **The button sweep** touches many SCSS files. Check each page in both themes on staging; it's easy to miss a variant.

## Implementation notes

**Slice 1: buttons and the banner gap (2026-12-13).**
- `styles.scss` has `.button` with `primary`, `secondary`, `quiet` and `danger`, plus `small` for cards and inspectors. They use the radius and colour tokens, have one disabled look (`opacity: 0.55`, `not-allowed`), and a hover that only changes colour.
- Every action button switched to them:
  - Dashboard, Flows, Templates and Settings (including the webhook secret card).
  - The builder's Publish and Turn off, Delete step, Add keyword, Add choice and Add save.
  - The celebration's close button.
  - The inbox's Take over and Hand back, Send a template in a closed chat, and the template picker's Send.
- The components keep their own class names (`.publish-button`, `.take-over` and so on), now for layout only. The specs still select by them.
- Icon buttons (theme toggle, zoom, composer send, remove ×) keep their own styles, since they're a different kind of control.
- Removed along the way:
  - The closed-chat button's hover scale with an overshooting curve, which broke the no-bounce rule.
  - Publish's shadow.
  - A mix of pill and control radii, and of 600 and 700 weights.
- The team banner (`.handover` in `chat-view.scss`) now has a 12px margin below it as well as above, so it no longer sits flush against the messages.

**Slice 2: paged chat history (2026-12-13).**
- inbox-service: `GET …/messages` takes `before` (a message ID) and `limit` (default 50, 1 to 100). It answers up to `limit` messages, still oldest first: the newest ones, or the ones just before `before`. A page shorter than the limit means the chat's start.
  - Keyset paging on `(sent_at, stored_at, id)` in `MessageRepository`: `findNewestOf` and `findOlderThan`, both newest first with Spring Data's `Limit`, and `ConversationService` turns the page round. The ID is the last tie-breaker so pages never skip or repeat a message. The existing `(conversation_id, sent_at, stored_at)` index covers it, so no migration.
  - `findOlderThan` compares against the `before` message in a subquery, so the entity needed no new getter.
  - Errors: 400 (`InvalidPageException`) for a limit outside 1 to 100; 404 (`MessageNotFoundException`, "This message isn't in this chat.") for a `before` that isn't in the chat, including another chat's or another workspace's message.
  - `findHistoryOf` is gone: nothing else used it.
- Frontend:
  - `InboxService.messages` asks for `?limit=50` (`MESSAGES_PAGE_SIZE`), and `olderMessages(conversationId, before)` fetches a page before it.
  - `InboxPage.messageList` is a `linkedSignal` over the chat ID and the newest page: everything the chat has loaded, oldest first. A reload of the newest page replaces its part and keeps whatever is older in front of it, because the newest page is always the chat's last messages. So a new message pushing one out of the newest page doesn't lose it, and status changes still move the ticks. Another chat starts again from its own newest page.
  - `hasOlder` is true while the newest page is full and no older page has come back short. `loadingOlder`, `reachedStart` and `olderFailed` reset with the chat. A failed page shows the usual "Couldn't refresh" alert.
  - `ChatView` puts a marker row at the top of the messages while there may be more, watched by an `IntersectionObserver` on the scroller; seeing it emits `loadOlder`. While a page loads, a "Loading older messages…" row of the same height takes its place, and a fresh marker comes back after, so a marker still on screen asks again (a short chat on a tall screen fills up page by page).
  - Scroll position: `ChatView` keeps the distance from the bottom on every scroll. A new last message (or another chat) goes to the bottom, as before. A new first message means older ones arrived above, so it sets `scrollTop = scrollHeight - distanceFromBottom`. `overflow-anchor: none` on the scroller stops Chrome's own scroll anchoring from moving it a second time. Safari has no scroll anchoring, so doing it by hand is the one way that works everywhere.
- Checked on staging with Robin Fields' chat (102 messages): it opened with 50 at the bottom, the top loaded 50 more with the message being read staying exactly in place, and the next time loaded the last 2 and the marker went away. Three requests in all.

**Slice 6: collapsible sidebar (2026-12-13).**
- A toggle at the top of the rail, beside the brand, folds it from `--rail-width` (232px) to `--rail-width-collapsed` (80px), with a 150 ms transition on the grid column.
- Collapsed, the nav shows icons with the label as a tooltip. The labels are visually hidden rather than `display: none`, so the links keep their accessible names. The account chip folds to the avatar and Sign out; switching workspace needs the rail open.
- The choice is saved in `localStorage` (`hatch-sidebar-collapsed`).
- A route with `data: { collapseSidebar: true }` opens with the rail folded. Only `flows/:id` has it. The shell reads the flag from the deepest route on every `NavigationEnd`, so it knows nothing about URLs.
- Opening the rail on such a page lasts for that visit only and isn't saved. Leaving the builder brings back the saved choice.
- The phone layout (under 760px) has no rail, so the toggle is hidden there and the collapsed styles only apply above it.
- Two new icons, `collapse` and `expand` (a panel with a chevron).

## Problems faced

### 2026-12-13: the chat jumped by one row when older messages arrived
**Problem:** on staging, after scrolling to the top of a long chat, the message being read moved down 26px when the older page arrived.
**Why:** the marker at the top was 1px and the "Loading older messages…" row that replaced it was about 26px. The marker scrolling into view and the scroll event land in the same frame, so the distance from the bottom was sometimes measured with the taller row already in, and the restored position was off by the difference.
**What we did:** made the marker and the loading row the same height (24px), so swapping one for the other changes nothing above the messages. Measured again on staging: 95px from the top before and after. Lesson: anything that appears above the reading position while it's kept by hand has to keep its height.

<!--
### YYYY-MM-DD: <short title>
**Problem:** what happened and how we noticed.
**Why:** the cause.
**What we did:** the fix or workaround, and what we learned.
-->

## Bugs fixed

<!--
### YYYY-MM-DD: <short title>
**Symptom:** what went wrong, from the outside.
**Cause:** the real cause.
**Fix:** what changed.
**Test:** the test that now covers it.
-->

## Testing

## Decisions

## Follow-ups

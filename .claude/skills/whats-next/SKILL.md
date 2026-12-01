---
name: whats-next
description: Tell me where Hatch stands and give me the next small, concrete step. Use this at the start of a session, when I've been away from the project, or when I ask "where are we", "what's next", "what should I work on", "where did we leave off" or anything like it.
---

# What's next

I do this project next to a full-time job, often after a gap. This skill gets me back in quickly and makes the next step small enough to actually start.

## Steps

1. **Read the state:**
   - `claude-kit/features/board.md`: the current milestone and the features.
   - For any feature `in progress`: its `technical.md` (unticked slices, the latest problems, follow-ups).
   - The last few entries in `claude-kit/decisions.md`.
   - If this is a git repo: `git status` and the last few commits.
2. **Answer briefly, in this shape:**
   - **Where we are:** milestone and feature, in one or two lines.
   - **Last thing done:** one line.
   - **Next step:** one concrete step I can finish in a single sitting of an hour or two, and what "done" looks like for it.
   - **Blockers or open questions:** only if there are any.
3. **Offer to start that step now.** If nothing is in progress, suggest the next feature for the current milestone and offer to run `feature-start` for it.

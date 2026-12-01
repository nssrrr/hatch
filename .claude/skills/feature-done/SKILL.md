---
name: feature-done
description: Finish a Hatch feature properly. Review the code against my principles, run the tests, complete the feature's technical and product docs, and update the service knowledge files, decisions log and feature board. Use this whenever I say a feature is done, finished, complete or ready, or ask to wrap it up or close it out.
argument-hint: [feature number or slug]
---

# Finish a feature

Feature: $ARGUMENTS. If that's empty, use the feature marked `in progress` on the board. If more than one is in progress, ask me which.

The point of this step: once a feature is closed, its docs and the knowledge files tell the truth about what was built. Future sessions and my report rely on that.

## Steps

1. **Review.** Use the `principles-reviewer` agent on the files this feature changed. Fix what it finds. If you disagree with a finding, tell me why instead of quietly skipping it.
2. **Test.** Run the tests for every service the feature touched. Don't carry on with failing tests. Note what's covered and what was only checked by hand.
3. **Finish `technical.md`:**
   - Implementation notes: what we built, where it differs from the plan and why, and the key classes and files.
   - Problems faced and Bugs fixed: make sure they're complete. Go back through the conversation, and the commits if there's git history, for anything that was missed.
   - Testing, Decisions (links) and Follow-ups.
   - Status `done` and the Done date.
4. **Finish `product.md`.** Update it to match what was actually built. Fill in Demo: how to show the feature in two minutes, step by step. Set the status to `done`.
5. **Update the knowledge files.** For each service touched, update its file in `claude-kit/knowledge/`: what it owns, events, endpoints, key rules, gotchas, status. Add the feature to its Features list. Anything still not built stays marked as planned.
6. **Decisions.** Anything decided along the way that isn't in `claude-kit/decisions.md` yet goes in now.
7. **Board.** Set the status to `done`. If this finishes a milestone, move the `← current` marker to the next one.
8. **Report back** in a few lines: what shipped, anything left over, and the suggested next step.

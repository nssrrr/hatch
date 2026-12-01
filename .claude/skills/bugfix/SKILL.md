---
name: bugfix
description: Fix a bug in Hatch the disciplined way. Reproduce it, prove it with a failing test, fix the real cause, and log it in the feature's technical doc. Use this whenever I report a bug, paste an error or stack trace, or say something is broken, failing, wrong or not working, even if I just paste the error with no explanation.
argument-hint: <what's wrong>
---

# Fix a bug

Bug: $ARGUMENTS

## Steps

1. **Reproduce it.** Find the smallest way to make it happen. If you can't reproduce it, tell me what you tried. Don't guess-fix: a guessed fix hides a bug instead of removing it.
2. **Find the real cause**, not just the line that throws. Say it in one sentence before changing anything.
3. **Write a failing test** that shows the bug, where that's practical. If it isn't (for example, it only happens against Meta's live API), say so and say how you'll check the fix instead.
4. **Fix it** with the smallest change that removes the cause. The code principles apply to fixes too.
5. **Run the new test and the related tests.**
6. **Log it.** Add an entry under "Bugs fixed" in the `technical.md` of the feature it belongs to, using the format in that section: date, symptom, cause, fix, test. Find the feature on `claude-kit/features/board.md`. If it doesn't belong to any feature, add it to the feature currently in progress and say so.
7. **Keep the lesson.** If the cause teaches something about Meta, RabbitMQ, Angular or our own design that would bite again, add a line to the Gotchas section of that service's knowledge file.
8. **Tell me** the cause and the fix in two or three lines.

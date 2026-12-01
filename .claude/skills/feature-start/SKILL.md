---
name: feature-start
description: Start a new Hatch feature the proper way. Plan it, create its technical.md and product.md from the kit templates, add it to the feature board, and get my OK before any code is written. Use this whenever I ask to build, add, start or work on a feature, or say something like "let's do the inbox" or "next up is template sync", even if I don't say the word "feature". Not for small fixes or bugs (use bugfix for those).
argument-hint: <feature idea>
---

# Start a feature

Feature idea: $ARGUMENTS

Every feature gets two docs: a technical one (how we build it, what went wrong) and a product one (what it means for the business). They're the memory of this project and the raw material for my FYP report, so they start now, not at the end.

## Steps

1. **Get the context.** Read `claude-kit/features/board.md` and the knowledge file in `claude-kit/knowledge/` for every service this feature touches. Check `claude-kit/decisions.md` for anything relevant.
2. **Size it.** A feature should take a few sittings, not weeks. If it's bigger, propose a split and agree it with me first.
3. **Ask only what changes the plan.** If something is unclear and the answer would change the design, ask. Otherwise make a sensible call and write it down as an assumption in the plan.
4. **Number and name it.** Take the next free number on the board (three digits) plus a short kebab-case slug, e.g. `claude-kit/features/004-template-sync/`.
5. **Write the product doc.** Copy `claude-kit/templates/product.md` into the folder and fill in everything except Demo. Write it for a business reader: no class names, no tech.
6. **Write the technical doc.** Copy `claude-kit/templates/technical.md` and fill in the summary and the whole Plan section. Leave Implementation notes, Problems, Bugs and Testing empty for now.
7. **Slice it.** Break the plan into thin slices that each run end to end. The first slice should give something visible quickly, because on this project momentum matters more than completeness.
8. **Add it to the board** with status `planned`.
9. **Check with me.** In a few lines: the slices, the assumptions, and anything risky. Wait for my go-ahead before writing code.
10. **On go:** set the status to `in progress` on the board and in both docs, fill in the Started date, and start on slice 1.

## While the feature is being built

- Tick slices off in `technical.md` as they land.
- Log problems and bugs in `technical.md` **when they happen**. Waiting until the end loses the details, and those details are what make the report's challenges chapter worth reading.
- New or changed events go in `claude-kit/knowledge/shared-events.md` straight away, since other services depend on them.
- When all slices are in, run `feature-done`.

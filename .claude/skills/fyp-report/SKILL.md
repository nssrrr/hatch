---
name: fyp-report
description: Draft or update chapters of my final year project report from the Claude kit, using the product docs, technical docs, decisions log and knowledge files. Use this when I ask for report content, a report chapter, or material for my FYP write-up or presentation.
argument-hint: [chapter, e.g. "implementation", or "all"]
disable-model-invocation: true
---

# FYP report

Chapter: $ARGUMENTS. If that's empty, list the chapters with how much material each one has so far, and ask me which to write.

Output goes in `docs/report/`, one Markdown file per chapter (`01-introduction.md`, `02-requirements.md`, and so on).

## First time only

If `docs/report/README.md` doesn't exist, ask me for my university's required structure, word limits and writing style (first person or not, referencing style), and save the answers there. Follow that file from then on. It overrides the default chapters below.

## Default chapters and their sources

| Chapter | Built from |
|---|---|
| Introduction | `CLAUDE.md` (about the project), the Problem sections of the product docs |
| Requirements | User stories and Out of scope in the product docs |
| Design and architecture | The architecture in `CLAUDE.md`, `claude-kit/knowledge/*.md`, `claude-kit/decisions.md` |
| Implementation | Plan and Implementation notes in the technical docs |
| Challenges | Problems faced and Bugs fixed in the technical docs |
| Testing | Testing sections of the technical docs |
| Evaluation | "How we'll know it works" in the product docs, plus any real results I give you |
| Conclusion and future work | Follow-ups and Out of scope |

Feature docs live in `claude-kit/features/NNN-slug/`.

## Rules

- **Don't invent anything.** No made-up results, numbers, user feedback or features. Use only what's in the kit or what I tell you. Mark gaps as `[TODO: ...]` so I can see them.
- Explain the *why* behind design choices, using the decisions log. Examiners care more about reasoning than about lists of technologies.
- Use Mermaid for diagrams (architecture, message flow, sequences).
- End each chapter with a "Sources" list of the kit files you used, so I can check them.
- If a chapter already exists, keep my manual edits. Add to it or adjust it; don't rewrite it from scratch.

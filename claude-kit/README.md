# Claude kit

How Hatch gets built with Claude. It's a small pipeline with three parts: rules Claude always follows, knowledge it reads before touching a service, and two docs per feature that record what we built and why.

## What's in here

```
claude-kit/
  README.md                this guide
  principles/
    code-principles.md     my code rules (always loaded through CLAUDE.md)
  knowledge/
    <service>.md           one per service: what it does, owns, talks to, rules, gotchas
  features/
    board.md               milestones and the feature list (always loaded through CLAUDE.md)
    NNN-slug/
      technical.md         plan, implementation, problems, bugs, testing
      product.md           the feature as a business sees it
  decisions.md             decisions and why we made them
  templates/               technical.md, product.md, knowledge.md
  hooks/
    check-principles.mjs   checks code against the principles after every edit
```

Claude Code only looks for skills, agents and hook settings in `.claude/`, so those live there:

```
.claude/
  settings.json            runs the principles hook after every edit
  skills/                  whats-next, feature-start, feature-done, bugfix, sync-knowledge, fyp-report
  agents/
    principles-reviewer.md reviews code against the principles
```

## How it fits together

```mermaid
flowchart LR
    N["/whats-next"] --> S["/feature-start"]
    S -->|plan, 2 docs, board| B[Build in slices]
    B -->|every edit| H[principles hook]
    B -->|bug| F["/bugfix"]
    F -->|logged in technical.md| B
    B --> D["/feature-done"]
    D -->|review, tests, docs, knowledge, board| N
    D -.-> R["/fyp-report"]
```

- **Always loaded:** `CLAUDE.md` pulls in the code principles and the board, so every session starts with the rules and the current status.
- **Loaded when needed:** each service folder has a one-line `CLAUDE.md` that pulls in its knowledge file. Claude gets that knowledge as soon as it reads a file in the folder.
- **Checked automatically:** after every edit, the hook checks Java, TypeScript and Angular templates for `else`, nesting, wrapped lines, long chains and `Impl` classes. Anything it finds goes back to Claude to fix.

## Commands

| Command | When |
|---|---|
| `/whats-next` | Start of a session, or after time away. |
| `/feature-start <idea>` | Starting anything bigger than a small fix. |
| `/bugfix <what's wrong>` | Any bug, any time. |
| `/feature-done [feature]` | When all slices of a feature are in. |
| `/sync-knowledge <service>` | A knowledge file has drifted from the code. |
| `/fyp-report [chapter]` | Drafting report chapters from the kit. |

The first five also run on their own when what I say matches them. `/fyp-report` only runs when I call it.

## Checking code by hand

```
node claude-kit/hooks/check-principles.mjs services frontend
```

It prints every finding and exits with 1 if there are any, so it can go into CI later. It's a heuristic, not a parser: it catches the common cases, and the `principles-reviewer` agent covers the rest.

## Adding things

- **A new service** (ask first): copy `templates/knowledge.md` to `knowledge/<service>.md`, add a one-line `CLAUDE.md` in the service folder that imports it, and add the service to the architecture table in the root `CLAUDE.md`.
- **A new skill:** add `.claude/skills/<name>/SKILL.md`, then list it in this README and in the pipeline section of `CLAUDE.md`.
- **A new rule:** add it to `principles/code-principles.md`. If it can be checked mechanically, add it to the hook too.

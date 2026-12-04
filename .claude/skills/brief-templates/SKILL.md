---
name: brief-templates
description: Fill-in templates the main session copies into Agent prompts and messages: implementer, reviewer, delta reviewer, fix round, remote PC session task, client check request. Read before launching any agent.
---

# Brief templates

Copy one block, fill the `<placeholders>`, delete lines that do not apply. Keep it short: point to files, give line
ranges, never restate them (`docs/workflow.md`). The implementer already reads CLAUDE.md and its agent file.

## Writing the implementer brief

- **Task:** one line, plus the PRD sections by number, the milestone page and the item's state file
  `milestones/<M>/item-<NN>.md` (milestone notes) (written by the implementer).
- **Scope:** a numbered list with the owner's decisions; name the open choices it may make and must report.
- **Paths it owns**, if anything runs in parallel; otherwise say it owns the chunk.
- **Known facts** from this session (exact types, config keys, the files to start from), marked when guessed. Tell it
  to read line ranges or grep hits, not whole files: everything read stays in context and is re-sent every turn.
  For displays, the controller and logic, point to the context pack (`docs/context/displays.md`, `controller.md`,
  `logic.md`) instead of file lists.
- **Risk tier:** say whether the PR will get a review (risky) or merge on CI (normal), so it self-checks accordingly.
- **Pre-checks:** answer cheap questions before launching: if the item says "check what exists" or depends on an
  outside mod or API, do one search or `rg` yourself and put the answer in the brief (REI/EMI, 2026-10-10: the
  implementer spent context finding EMI had no 26.1.2 build). Name the test cases the PR must add, so a missing test
  doesn't cost a separate fixer run.
- **Model:** pass `model: "sonnet"` for mechanical and UI work (renames, docs, guide pages, texture drafts, display
  sources, screens); keep the default for persistence, transfers, planners, network logic and anything near the api.
- **One implementer per item or PR** (owner, 2026-10-10): a long-running implementer re-sends its whole, growing
  context on every turn, which was most of our usage. Start a fresh one from the milestone page for the next item;
  continue the same one only for fixes on its own open PR. Run implementers in parallel only when their areas share no
  code.
- **One PR per feature** (owner, 2026-12-04): split the *work*, not the PR. An item expected to exceed ~1,500 changed
  lines gets fresh implementers in sequence on the same branch, each adding a commit (for example backend, then
  screen), because carried context grows with every turn (usage measurement, 2026-10-10). No stacked PRs: each PR
  means a CI run, and every squash merge leaves the next stacked PR in conflict. Only a Lib api change that other work
  builds on gets its own PR first, merged before the next part starts. Compat-only and other normal work goes in one
  batch PR. Point the brief at the area's context pack in `docs/context/` when one exists.
- **Fixes after review or a CI failure:** for a fix under ~50 lines, start a fresh Sonnet implementer with the PR
  number, the failure or reviewer points and the suspected cause, instead of resuming the original implementer. A
  resumed implementer re-sends its whole earlier context (~200k) on every turn; a fresh one starts at ~20k. Resume the
  original only for larger rework where its memory of the code pays off.

## 1. Implementer (new PR)

```
Task: <one line>. Plan/ADRs: <PRD §n, milestones/<M>/item-<NN>.md, docs/adr/<file>>.
Owner decisions: <numbered list>. Open choices you may make and must report: <list or none>.
Scope: <numbered list>. Out of scope: <list>.
You own: <paths>. Do not touch: <paths>.
Read first (line ranges, not whole files): <path:from-to>, <path:from-to>.
If the request leaves open what the owner wants, stop and ask me; do not build your own reading.
Risk: <trivial|normal|risky>; label the PR with it. <Risky: a reviewer follows. Normal: you self-check, CI merges.>
Tests that must fail when the code is broken: <cases>. Add them.
Local checks, first run: full build, unit tests and the GameTests for <prefix_*>. Push only when green.
Commit ends with: Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
PR body ends with: 🤖 Generated with [Claude Code](https://claude.com/claude-code)
Never write the owner's real name anywhere (code, commits, PR, docs).
Report (at most 150 words): PR number, what changed, risks or guesses, what the owner should decide.
```

## 2. Reviewer (first review)

```
Review PR <#n> (for a big PR: review commits <sha..sha>; one verdict on the head). Context: <issue, ADR, item file, implementer report>.
Focus: <two or three points>.
Root rules: no dupe or loss of items or fluids; no tickers on cables or idle devices; no allocation on hot paths;
ADR-0002: `common` imports only NeoForge's transfer, fluids, capabilities and model.data; the rest goes through `Platform`.
Name every vacuous test (one that passes with the fix removed) and say what it should assert.
Output: Must / Should / Nit, each as `path:line - problem - fix`. End with exactly one line:
Verdict: Approve   or   Verdict: Request changes
```

## 3. Delta reviewer

```
Re-review PR <#n>. Look only at commits after <sha> (the first review): `git diff <sha>..HEAD`.
Earlier findings: <numbered list, must/should>.
Check each fix is right and that its test fails without the fix (revert it locally and run). Name vacuous tests.
Do not re-review the rest. Output: finding, fixed or not, new issues. End with exactly one line:
Verdict: Approve   or   Verdict: Request changes
```

## 4. Fix round

```
Fix PR <#n> (branch <branch>). Findings: <numbered list: path:line - problem - fix>.
Who: under ~50 lines, a fresh Sonnet (this brief, plus the PR number and suspected cause); larger rework resumes the
original implementer by SendMessage.
Add a test per must that fails without the fix. Local checks: build, unit tests and the targeted GameTests <prefix_*>.
Push to the same branch without force. Stacked PRs: merge the base into each child and push (`scripts/pr.sh merge`).
Commit ends with: Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
Report (at most 100 words): what was fixed per finding, anything disputed. Three failed rounds: stop and report.
```

## 5. Remote PC session task (SendMessage to the PC's Remote control session)

```
Run this as a background subagent in its own worktree (`.claude/worktrees/<name>`, branch <branch> off origin/main).
When it finishes, forward its final report to me unchanged.
<the implementer template (1), filled in>
```

## 6. Client check request to the owner

```
Check <what> in the dev client.
Worktree: <path> (branch <branch>). Run: ./gradlew :storage:neoforge:runClient
In game: <command, e.g. /maxtech_storage showcase <station> here>
Look at: <two or three things>. Expected: <one line>. Tell me what looks wrong; screenshots are welcome.
```

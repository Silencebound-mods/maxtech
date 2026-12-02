# ADR-0021: Research in Lib

Date: 2026-12-02
Status: Accepted

## Context

Storage's research (about 3,700 lines, 49 entries, gates in 29 files) was the only research there was, and it kept its
own anchor-based teams on top of the owner security check, with Storage's `TeamSource` falling back to "the research
team": a circular dependency. Farms (FM3) needs the same engine: gated vats, a lab and an experiment bench. A second
copy would double the saves, sync and gate code, and two mods would disagree about who a team is. Gates sit on
machine paths, so a check must not allocate or poll (PRD §8.1).

## Options considered

1. **Stay in Storage; Farms uses Storage's api.** No move, but mods may use each other only through Lib's api.
2. **Copy the engine into Farms.** Fast, but two engines to fix and two team models.
3. **Move the engine into Lib, one tree per mod.** Lib owns rules, saves, sync, gates, items and commands; each mod
   keeps its own tree, option types, screen and config. More api to keep stable; the engine gets its second user early.
4. **One shared tree for all mods.** Entries from several mods in one screen; mods could not ship or edit their tree
   alone, and balance would be shared.

## Decision

Option 3 (owner, 2026-11-30). `lib.api.research` (experimental until Storage and Farms both run on it):

- A mod registers a `TreeSpec` at construction; Lib creates a synced datapack registry per tree, so existing JSON paths
  and pack or KubeJS edits stay valid. Mods add option types (Storage `task` and `puzzle`, Farms `experiment`).
- Progress is saved per tree in the Overworld, keyed by Lib's team (`lib.api.team`), not by the mod's own anchors.
  A `LegacyImport` brings a mod's earlier save in once, adopting teams lazily because team mods may load late.
- A `Gate` holds the indices of the entries granting its unlock, so a check is one map read and a bit test. Machines
  sleep on `Waiters` and are woken on completion, team change or mode off; nothing polls.
- The view is menu-scoped, the completed set is a small display-only snapshot, and the server decides everything.
- The items, loot modifier and commands are Lib's, registered by each mod under its own ids.

## Consequences

- Farms builds its research on Lib's api alone; Storage lost about 1,800 lines and its team fallback. Team sharing now
  comes from Lib's team sources.
- Storage keeps a thin `ResearchUnlocks` for one minor. Old saves stay untouched, so a downgrade still loads.
- A tree must be registered during mod construction; a late registration is refused.
- The api is experimental and may change while Farms is the second user. Entry ids, counter names and option type
  names are saved data and must stay stable.
- A team that was shared only through a mod without a Lib source stops sharing until a source exists.

# ADR-0022: Multiblocks in Lib

Date: 2026-12-02
Status: Accepted

## Context

Storage had two copies of "blocks that touch form one thing": the controller (elected primary, saved members, hand-over
when the primary breaks, merge by age) and the crafting CPU (a required core, unsaved parts, conflicts). Each had its
own fill, size cap, connected-texture maths and growth preview. Farms needs the same for lab clusters, and mods may use
each other only through Lib's api. Fills must not tick, load chunks or allocate on hot paths (PRD §8.1), and no item or
FE may be lost on merge, split or hand-over.

## Options considered

1. **Leave both in Storage; Farms copies.** No risk now, but three fills, three texture models, diverging rules.
2. **Share only pure helpers (fill, connection maths).** Less api, but each mod still wires events, saving and previews.
3. **One base in Lib for both kinds (elected and designated), free-form first.** One index, events, saved state,
   model and preview; more api to keep stable.
4. **Free-form and fixed patterns in one go.** Patterns have no user yet.

## Decision

Option 3 (owner, 2026-12-01; all recommendations of the design taken). `lib.api.multiblock`, experimental until a
fixed-pattern machine ships:

- Both core modes: elected (oldest wins a merge, hand-over on break) and designated (a core block; two cores on the
  same parts are a conflict, by default neither works).
- A per-level index (position to multiblock) for loaded members, filled from the core's saved list on load. Saved on the
  core only; a type may save nothing (CPU) and refill once.
- Size: a limit (research) darkens members beyond it; a ceiling from config bounds every fill; blocks past the ceiling
  join nothing. Refills are synchronous, coalesced into one block tick per core.
- Unloaded chunks: known members stay, the fill never loads chunks, multiblocks ignore `networks.unloadedChunkMode`.
- Connected textures: block-state bits by default, model data for members with a block entity; one Lib model.
- Previews: one payload pair and a `PreviewSource` per type. Mod-specific parts (cards, FE, records) stay in the mod's
  `MultiblockLogic`.

Storage's CPU (Lib 0.33, Storage PR 4) and controller (PR 5) run on it; beta controller saves map into Lib's record
behind a save-version bump.

## Consequences

- Storage lost its fill, election, texture and preview code; Farms can build on the api alone.
- A rule fixed once applies to both kinds; a mistake in the index shows in both.
- Controller saves from before the move load, but the new format is one-way (no downgrade).
- Blocks changed without `onRemove` are caught on core load or the next refill, not at once.
- Fixed patterns are not built; the api is experimental and may change until one has a user.

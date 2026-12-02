# `lib.api.multiblock`, `lib.neoforge.api.multiblock`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there. Why it lives in Lib:
[ADR-0022](../../adr/0022-multiblocks-in-lib.md).

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.multiblock`** | Blocks that touch form one structure with a core that holds its state; free-form shapes only. Since Lib 0.30.0 (level integration 0.31.0, client 0.33.0). Nothing ticks. | experimental |
| `MultiblockType`, `MultiblockType.Builder`, `FreeForm`, `MultiblockShape` | A kind of multiblock, built with `FreeForm.builder(id, MemberRule)` as a constant: core mode, conflict and join rules, limit, ceiling, saved state, logic, connected textures. | experimental |
| `MemberRule`, `MemberRole`, `CoreMode`, `JoinRule`, `ConflictRule` | Which blocks are members or cores, designated or elected core, which neighbours join, what two designated cores on the same parts do. | experimental |
| `Multiblocks` | `find`, `core` queries and the hooks a member block calls from `onPlace`, `onRemove` and its scheduled tick; `updateLimit`, `newCore`. | experimental |
| `Multiblock`, `MultiblockLogic` | The server-side view of one multiblock (core, state, members, dark members, working) and the events it fires. | experimental |
| `MultiblockCore` | Held by a core's block entity: saves and restores its multiblock. | experimental |
| `ConnectedFaces`, `MultiblockConnections` | Connected-texture maths; the six connection bits and the optional `formed` property. | experimental |
| `MultiblockPreviews`, `PreviewSource`, `FreeFormPreview`, `Need` | The in-world preview (members, ghost cells, action-bar lines) and its per-type source. | experimental |
| **`lib.neoforge.api.multiblock`** `MultiblockModelData` | The model property `CONNECTIONS` for members with a block entity. | experimental |

## Types

`MultiblockType` is one constant per kind. `MemberRule` tells members from other blocks by block state; it runs for
every block a fill reads, so it is a tag or block check.

- **Elected** (`CoreMode.ELECTED`): every member is a possible core. The oldest (`placedAt`) holds the state; when it
  is broken the state moves to the next oldest (`coreMoved`). Storage's controller works this way.
- **Designated** (`CoreMode.DESIGNATED`): a block with role `CORE` is required; parts reach it face to face. Two cores
  never join each other. Storage's crafting CPU works this way.

`JoinRule` decides which neighbouring members join (default: all six faces). It must be symmetric and cheap.

## Needs and lines

`Need(key, tone, args)` is one lang-keyed line ("room for 12 more blocks", "over its size limit"). A `PreviewSource`
returns the growth cells, whether one more block helps and the needs; `FreeFormPreview` is the source for free-form
types, with standard lines for conflict, dark members, full and room. A mod adds its own lines.

## Limits and dark members

`limit` says how many members are active; the rest are dark (counted, not working). `ceiling` is a hard bound on
members (default 4096, a config value in the mod): a block that would join a multiblock at the ceiling belongs to
none. Both count the core. A change of the limit (research, config) goes through `Multiblocks.updateLimit`, which
lights or darkens members and fires `limitChanged`.

## Merge, split, conflicts

- Placing next to one multiblock appends to it; next to several merges them. Oldest wins; `merged(survivor, absorbed)`
  lets the logic move the absorbed state.
- A break marks the multiblock and the core refills on its next block tick (several changes in one tick cost one fill).
  Members cut off become new multiblocks (`split`); elected ones get a fresh state, so move shared items in the logic.
- Designated: two cores on the same parts are a conflict. `NONE_WORK` (default): neither works; `OLDEST_WINS`: the
  first placed does. Each core keeps its own view and state.
- Events run on the server thread inside place, break or the coalesced tick, never per tick. Don't place or break
  members from them.

## Unloaded chunks

A fill never loads a chunk. Known members in unloaded chunks stay members, and a link toward an unloaded block keeps
its old look. A multiblock whose core is unloaded is inactive and leaves the level index; the core's load restores it.
Multiblocks ignore `networks.unloadedChunkMode`.

## Connected textures

`connectedTextures()` on the type makes Lib write each member's connections after a change. Block-state bits are the
default (the six `down`..`east` properties from `MultiblockConnections.properties()`, plus `formed` if wanted);
members with a block entity may hold them in model data (`MultiblockModelData.CONNECTIONS`) instead. The model is
`"loader": "maxtech_lib:connected"` (sprites per edge mask, an optional `unformed` texture). The frame shows only on the
multiblock's outer edges; dark members connect like active ones.

## Previews

`MultiblockPreviews.register(type, source)`. While a player holds a member block the client asks every 10 ticks;
the server answers with the nearest multiblock within 8 blocks: members outlined (red in a conflict), ghost cubes
(green when one more block helps, amber when not), the first `Need` in the action bar. Caps: 1024 members, 512 growth
cells, 64 lines. Nothing runs while no member block is held.

## Saved state

The core's block entity holds a `MultiblockCore` (`Multiblocks.newCore(type)`), calls `load`/`save` and `onLoad`/
`onChunkUnloaded`. Saved: core position, `placedAt`, members, dark members, the limit at the last fill and the state
(codec from `saveState`), under `SaveFormat` "multiblock" v1. Loading searches nothing; each saved member in a loaded
chunk is checked once. `saveMembers(false)` types save nothing and refill on the core's next tick (Storage's CPU).
Members with a block entity keep their own data; a core's saved data copied elsewhere is ignored.

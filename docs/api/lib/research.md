# `lib.api.research`, `lib.neoforge.api.research`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there. Why it lives in Lib:
[ADR-0021](../../adr/0021-research-in-lib.md).

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.research`** | A research engine each mod uses for its own tree: a synced datapack registry of entries, per-team progress saved per tree, gates for machines, waiters instead of polling. Since Lib 0.30.0 (sync, items and commands 0.34.0, legacy import 0.35.0). | experimental |
| `TreeSpec`, `TreeSpec.Builder` | A tree: registry id, option types, mode and scale suppliers, points per token, advancement points, tier range, renames, gated entries, scope, legacy import. | experimental |
| `ResearchTrees` | `register(spec)` at mod construction, `gate(spec, unlock)`, `modeChanged(spec)`. The other methods are Lib's. | experimental |
| `ResearchEntry`, `ResearchOption`, `ResearchOptionType`, `PointsOption`, `CounterOption` | An entry (tab, branch, order, tier, icon, `requires`, `any_of`, `unlocks`, `enabled`) and its options; `points` is built in, a mod adds its own types. | experimental |
| `Research` | The rules: `count`, `complete`, `spendPoints`, `useToken`, `addPoints`, `addToken`, `see`, `grant`, `revoke`, `reset`, `addListener`. | experimental |
| `ResearchData`, `ResearchState`, `ResearchTree` | Saved progress per tree and team; the compiled index of a tree. | experimental |
| `Gate`, `Gate.Cache` | The check for one unlock id; the cache keeps a machine's answer. | experimental |
| `Waiters` | Machines sleeping until a gate may open. | experimental |
| `ResearchMenuSync`, `ResearchView`, `ResearchAction` | The server half of a research menu, its view payload and its button ids. | experimental |
| `UnlockSnapshot`, `UnlockSnapshots` | Each tree's completed entries on the client, for tooltips and recipe viewers. | experimental |
| `ResearchNotesItem`, `SkipTokenItem` | Items a mod registers under its own ids. | experimental |
| `LegacyImport` | Reads a mod's own earlier research save once. | experimental |
| `ResearchMode`, `ResearchScope`, `ResearchListener` | Off, relaxed, standard, expert; team or player; completion callbacks. | experimental |
| **`lib.neoforge.api.research`** `ResearchLootModifier` | Puts a research item into vanilla `minecraft:chests/*` loot; one `Kind` per item. | experimental |

## Defining a tree

Build a `TreeSpec` and register it once while the mod is constructed (late registration is refused, because the
datapack registry is created at startup):

```java
TreeSpec TREE = TreeSpec.builder(MyMod.id("research")).option(ExperimentOption.TYPE)
        .mode(Config::researchMode).scale(Config::researchScale).pointsPerToken(Config::pointsPerToken)
        .advancementPoints(Config::advancementPoints).tiers(0, 5).build();
// at construction
ResearchTrees.register(TREE);
```

The registry id is the tree's id, so entries are JSON at `data/<ns>/<path>/<entry>.json` (for the tree
`maxtech_storage:research`, `data/maxtech_storage/research/`), editable by packs and KubeJS. Call
`ResearchTrees.modeChanged(TREE)` when the config loads or changes; going to off wakes every waiting machine.

## Entries, options, gates

An entry completes when its `requires` are done and any one of its `any_of` options is met. Options are `points` (a
cost, paid with `Research.spendPoints`) and the types the tree registered. A `CounterOption` completes by itself when
the mod calls `Research.count(team, counter, value)` and the counter reaches `target(scale)`; any other option
(puzzle, experiment) completes with `Research.complete(team, entry, option)` once the mod has checked the player's
action on the server. `Research.count` ignores a counter no option of the loaded tree reads, unless the spec
declares it with `TreeSpec.Builder.counter(name)`: a declared counter is kept and saved like the others (adding up
unless an option naming it keeps the highest), and the mod reads it with `team.counter(name)` to check conditions an
option can't express on its own. `"enabled": false` drops an entry and opens its unlocks for everyone. A skip token completes
any entry whose requirements are done.

Get a gate once into a static field and test it where a feature is used:

```java
static final Gate CLASS_3 = ResearchTrees.gate(TREE, MyMod.id("class_3"));
CLASS_3.test(level, machine.ownerRecord());   // a machine's or network's owner
CLASS_3.test(player);                          // true on the client; UnlockSnapshots.isUnlocked(gate) for display
```

A check is one map read and a bit test and never allocates. A machine that is blocked adds itself to
`Waiters.add(gate, owned, wake)` and does nothing until `wake` runs (completion, team change, mode off); a broken or
unloaded machine calls `Waiters.removeAll`. A machine that checks often keeps `gate.cache()`.

## Teams and scope

Progress belongs to the player's Lib team ([`lib.api.team`](team.md)); a player alone is a team of their own. FTB Teams
and vanilla teams are supported as team sources. `ResearchScope.PLAYER` keeps progress per player instead.

## Sync

The tree is a vanilla synced registry, so clients have the entries. A menu uses `ResearchMenuSync`, which sends a
`ResearchView` only while the screen is open and the team's progress changed; the screen draws it and sends
`ResearchAction` button ids. `UnlockSnapshot` (login, team change, completion, mode change) feeds
`UnlockSnapshots` for tooltips; it is display-only, the server decides.

## Items, loot, commands

Register `new ResearchNotesItem(props, tree, roll)` and `new SkipTokenItem(props, tree)` under your ids. For loot,
`ResearchLootModifier.kind(item, chance)` gives a `Kind`; register its `codec()` as a global loot modifier serializer
and write `create()` in datagen. `/maxtech research grant|revoke <players> <tree> <entry>` and `reset <players>
<tree>` (permission 2) are for game masters and quest mods; `grant` ignores requirements and mode.

## Legacy import

A mod whose research predates its tree on Lib passes `TreeSpec.Builder.legacyImport(server -> teams)`. Lib calls it
once for a world without a Lib save of the tree and keeps the teams until their members are looked up; then each
member's Lib team takes its legacy team's progress once. Old files are read only. `TreeSpec.Builder.rename` and `gated`
carry renamed or newly gated entries over from old saves.

## Saves and performance

One saved data file per tree in the Overworld, `maxtech_lib_research_<namespace>_<path>.dat`. The Lib GameTest
`perf_research_gate` keeps the budgets of 10,000 checks over 50 teams and of a completion with 1,000 waiters.

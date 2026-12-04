# MaxTech Lib api for 1.0

Inventory of Lib's public api before the 1.0 freeze (PRD §5.8, §5.10), as of Lib 0.29.0. The api is everything under
`dev.silencebound.maxtech.lib.api`, built from `lib/common/src/api` and published as `maxtech_lib-api`; addons compile
against it with `compileOnly(project(":lib:common", "modApi"))` or the published jar. Everything else in
`dev.silencebound.maxtech.lib` is internal, even where it is public Java.

Labels: **stable** = frozen at 1.0, a breaking change needs a Lib major bump. **experimental** = marked
`@ApiStatus.Experimental` (on the package and each type), may change in any minor version, also after 1.0. **internal** = should not be api; marked
`@ApiStatus.Internal` and to be moved out at the next major bump.

## Checks

- Every package, public type and exported member in the api source sets has Javadoc: `checkApiJavadoc`
  (build-logic `CheckApiJavadoc`, part of `check`) fails the build otherwise. Records must name every component with
  `@param`; `@Override` methods inherit their comment.
- javac's doclint runs on the api compile (`-Xdoclint:all/protected`, without the `missing` group), so malformed
  comments and broken `{@link}`s fail the build too. The `missing` group stays off because it demands `@param` and
  `@return` on every method, which the plain prose style here does not use.
- Content (purpose, threading, null or empty) is a review item; `docs/PR_REVIEW.md` lists it.
- Storage and Farms never use an `@ApiStatus.Internal` api type or member (the install points such as
  `Registrars.setFactory` or `Payloads.setBackend`, engine internals): `checkInternalApiUse` (build-logic
  `CheckInternalApiUse`, part of `check` in every mod project but Lib's) reads their compiled classes, main and tests,
  and fails on such a use. A use that must stay goes on `config/internal-api-allowlist.txt` with its reason; an entry
  nothing uses any more fails too. Since Lib 0.29.0, two entries, both in Storage's GameTest environment
  (`NetworkGraph.acquireProfiling`/`releaseProfiling` for the perf budgets).

## Packages and types

The api is `lib.api` (its package-info names the api and states that the rest of Lib is internal, stable) and
the packages below, one page each in `docs/api/lib/` with a row per type, so parallel PRs that touch different
packages don't edit the same file. A new package gets its own page and one line here, in alphabetical order.

- [`lib.api.carried`](lib/carried.md)
- [`lib.neoforge.api.client.conduit`](lib/client.conduit.md)
- [`lib.api.client.gui`, `lib.api.client.gui.input`](lib/client.gui.md)
- [`lib.api.client.resource`](lib/client.resource.md)
- [`lib.api.conduit`](lib/conduit.md)
- [`lib.api.conduit.model`](lib/conduit.model.md)
- [`lib.api.config`](lib/config.md)
- [`lib.api.energy`](lib/energy.md)
- [`lib.api.filter`](lib/filter.md)
- [`lib.api.guide`, `lib.neoforge.api.guide`](lib/guide.md)
- [`lib.api.info`](lib/info.md)
- [`lib.api.inventory`, `lib.neoforge.api.inventory`](lib/inventory.md)
- [`lib.api.machine`](lib/machine.md)
- [`lib.api.menu`](lib/menu.md)
- [`lib.api.multiblock`, `lib.neoforge.api.multiblock`](lib/multiblock.md)
- [`lib.api.net`](lib/net.md)
- [`lib.api.network`](lib/network.md)
- [`lib.neoforge.api.perf`](lib/perf.md)
- [`lib.api.recipe`](lib/recipe.md)
- [`lib.api.registry`](lib/registry.md)
- [`lib.api.research`, `lib.neoforge.api.research`](lib/research.md)
- [`lib.api.resource`](lib/resource.md)
- [`lib.api.save`](lib/save.md)
- [`lib.api.schedule`](lib/schedule.md)
- [`lib.api.security`](lib/security.md)
- [`lib.api.style`](lib/style.md)
- [`lib.api.team`](lib/team.md)
- [`lib.api.text`](lib/text.md)
- [`lib.api.transfer`, `lib.neoforge.api.transfer`](lib/transfer.md)
- [`lib.api.upgrade`](lib/upgrade.md)

### Counts

Generated from the api source sets by `python3 scripts/api-counts.py --update` (public top-level types per package;
the `lib.shim.*` packages are internal and left out). Since Lib 0.29.0 the script ignores annotations named only in
comments, which had counted the stable `conduit`, `network` and `save` types as experimental. Run it when a PR adds or removes api types or changes a label.

<!-- api-counts:begin -->

| Package | Types | Stable | Experimental | Internal |
|---|---|---|---|---|
| `lib.api.carried` | 4 | 0 | 4 | 0 |
| `lib.api.client.gui` | 30 | 0 | 30 | 0 |
| `lib.api.client.gui.input` | 1 | 0 | 1 | 0 |
| `lib.api.client.hologram` | 4 | 0 | 4 | 0 |
| `lib.api.client.resource` | 2 | 0 | 2 | 0 |
| `lib.api.conduit` | 17 | 4 | 13 | 0 |
| `lib.api.conduit.layer` | 4 | 0 | 4 | 0 |
| `lib.api.conduit.model` | 6 | 0 | 6 | 0 |
| `lib.api.config` | 5 | 0 | 5 | 0 |
| `lib.api.energy` | 11 | 0 | 11 | 0 |
| `lib.api.filter` | 1 | 0 | 1 | 0 |
| `lib.api.guide` | 2 | 0 | 2 | 0 |
| `lib.api.info` | 5 | 5 | 0 | 0 |
| `lib.api.inventory` | 5 | 0 | 4 | 1 |
| `lib.api.logic` | 20 | 0 | 20 | 0 |
| `lib.api.machine` | 5 | 0 | 4 | 1 |
| `lib.api.menu` | 21 | 0 | 21 | 0 |
| `lib.api.multiblock` | 18 | 0 | 18 | 0 |
| `lib.api.net` | 1 | 0 | 1 | 0 |
| `lib.api.network` | 8 | 1 | 7 | 0 |
| `lib.api.recipe` | 12 | 1 | 11 | 0 |
| `lib.api.registry` | 3 | 0 | 3 | 0 |
| `lib.api.research` | 24 | 0 | 24 | 0 |
| `lib.api.resource` | 10 | 3 | 7 | 0 |
| `lib.api.save` | 5 | 2 | 3 | 0 |
| `lib.api.schedule` | 5 | 0 | 5 | 0 |
| `lib.api.security` | 4 | 4 | 0 | 0 |
| `lib.api.showcase` | 12 | 0 | 12 | 0 |
| `lib.api.style` | 1 | 0 | 1 | 0 |
| `lib.api.team` | 3 | 0 | 3 | 0 |
| `lib.api.text` | 10 | 0 | 9 | 1 |
| `lib.api.transfer` | 9 | 0 | 8 | 1 |
| `lib.api.upgrade` | 3 | 0 | 3 | 0 |
| `lib.neoforge.api.client.conduit` | 3 | 0 | 3 | 0 |
| `lib.neoforge.api.guide` | 1 | 0 | 1 | 0 |
| `lib.neoforge.api.inventory` | 1 | 0 | 1 | 0 |
| `lib.neoforge.api.multiblock` | 1 | 0 | 1 | 0 |
| `lib.neoforge.api.perf` | 1 | 0 | 1 | 0 |
| `lib.neoforge.api.research` | 1 | 0 | 1 | 0 |
| `lib.neoforge.api.transfer` | 5 | 0 | 5 | 0 |
| **40 packages** | **284** | **20** | **260** | **4** |

| Internal package | Imports in `storage/` and `farms/` |
|---|---|
| `lib.shim` | 2293 |
| `lib.logic` | 841 |
| `lib.platform` | 233 |
| `lib.content` | 182 |
| `lib.conduit` | 99 |
| `lib.client` | 69 |
| `lib.energy` | 49 |
| `lib.sync` | 43 |
| `lib.resource` | 34 |
| `lib.save` | 31 |
| `lib.gui` | 25 |
| `lib.config` | 22 |
| `lib.highlight` | 19 |
| `lib.info` | 16 |
| `lib.tool` | 13 |
| `lib.text` | 12 |
| `lib.schedule` | 9 |
| `lib.showcase` | 7 |
| `lib.neoforge.compat` | 6 |
| `lib.facade` | 5 |
| `lib.MaxtechLib` | 4 |
| `lib.neoforge.datagen` | 4 |
| `lib.neoforge.platform` | 4 |
| `lib.registry` | 4 |
| `lib.viewer` | 4 |
| `lib.concurrent` | 3 |
| `lib.multiblock` | 2 |
| `lib.neoforge.guide` | 2 |
| `lib.guide` | 1 |
| `lib.level` | 1 |
| `lib.neoforge.ContentEnabledCondition` | 1 |
| `lib.neoforge.client` | 1 |
| `lib.research` | 1 |

<!-- api-counts:end -->

## Lib internals that Storage uses

Storage compiles against all of `lib:common` (`storage/common/build.gradle.kts`), not only the api jar, and imports
these internal packages (the import counts are in the generated table above). A third-party addon cannot use them
through the api jar.

| Package | Purpose | Label |
|---|---|---|
| `lib.platform` | Loader seam for `common` code. | internal |
| `lib.client.gui` | Screen helpers, side tabs and the editor toolkit; the Accent widgets are api since Lib 0.15.0. | internal |
| `lib.content` | Content builder (blocks, items, datagen declarations). | internal ("until it settles") |
| `lib.conduit` | Conduit block, block entity, item and per-conduit data. | internal |
| `lib.client` (top level) | Client glue. | internal |
| `lib.info` | Scanner and info entries (`InfoFormat` is api since Lib 0.24.0). | internal |
| `lib.energy` | FE buffers and transfer helpers. | internal; waits for the energy decision |
| `lib.resource` | Key interning, counts, palette codec. | internal |
| `lib.network` | `NetworkBootstrap`: config and lifecycle for `lib.api.network.NetworkManager`. | internal |
| `lib.text` | Rich text (text fitting is api since Lib 0.15.0). | internal |
| `lib.schedule` | `LevelTasks`: one scheduler per level, behind `lib.api.schedule.TaskSchedulers`. | internal |
| `lib.sync` | Synced lists for open screens. | internal |
| `lib.highlight` | World highlights. | internal |
| `lib.config` | Lib's own configs and the preset machinery behind `lib.api.config`. | internal |
| `lib.logic` | The logic rule engine (graphs, codec, compiler, evaluator); addons use `lib.api.logic`. | internal |
| `lib.multiblock` | The engine behind `lib.api.multiblock`. | internal |
| `lib.showcase` | The showroom hall, its saved state and the smoke test behind `lib.api.showcase`. | internal |
| `lib.guide` | Guide data for Lib's guide tags (the player's guide tasks). | internal |
| `lib.research` | Research payloads, `/maxtech research` and `ResearchEvents` (Storage's FTB Quests research tasks listen to it). | internal |
| `lib.save` | Versioned block entities and saved data files (save versions are `lib.api.save` since Lib 0.29.0). | internal |
| `lib.facade`, `lib.tool`, `lib.registry`, `lib.viewer`, `lib.concurrent` | Smaller helpers. | internal |
| `lib.neoforge.datagen`, `.platform`, `.compat` | Datagen providers, loader glue (the perf budgets became `lib.neoforge.api.perf` in Lib 0.19.0). | internal |

## Conduits from other mods

Supported since Lib 0.14.0 (ADR-0015, superseding ADR-0004; first user Farms, FM1). An addon on the api jar alone
registers a network type with its `NetworkLogic` (`lib.api.network`) and a conduit through
`Conduits.builder(modId, name, type)`. Lib makes the block, item and block entity, saves, syncs and draws them, takes
dyes and facades, and adds each conduit to its type's network. With `look(...)` Lib also supplies the block state file
and item model definition; a conduit without a loot table drops its own item. How-to, files to ship and the block
state format: `docs/api/conduit-addon.md`.

Not supported:

- Subclassing Lib's conduit block or block entity, now or later. Behaviour changes go through the builder's hooks
  (`ConduitWrenchHook`, `ConduitConnectionRule`); the conduit in the world is a `ConduitView` or `ConduitHost`.
- Replacing Lib's conduit model. A conduit marked `customModel` supplies its own quads through a `ConduitModelHook`
  (NeoForge api jar), but Lib's model still picks the parts, caches them and draws facades.
- Lib's content builder (`lib.content`) and conduit classes (`lib.conduit`) stay internal; Storage still uses them.

`ConduitType`, `ConduitTypes`, `ConduitFaceMode` and `ConduitState` stay stable. The addon entry points and the moved
helpers and engine types are experimental until Farms settles them.

## Findings and decisions

The owner decided the findings of the 1.0 inventory on 2026-10-15; Lib 0.9.0 carries the breaking ones.

1. **Storage depends on Lib internals, but pinned Lib like an addon.** Done: Storage pins exactly one Lib minor
   (`lib_version_range=[0.9,0.10)`), and a Lib minor bump moves the range in the same PR. The rule is in
   `docs/workflow.md` and `lib/CLAUDE.md`. Promoting the parts Storage needs to api stays post-1.0 work.
2. **The conduit api cannot be used alone.** Done: third-party conduit types were not supported in 1.0; superseded in
   Lib 0.14.0, where addons register conduits through `Conduits` (section above, ADR-0015). The package stays stable.
3. **Nullable returns.** Done: `ConduitType.createState()` returns `Optional<ConduitState>`, `CarriedItems.locate` and
   `CarriedItemSource.locate` return `Optional<CarriedSlot>`. `BlockInfoRequest.side` and `hit` stay `@Nullable`
   record components, documented.
4. **Experimental at 1.0.** Done: `lib.api.guide` and `lib.api.carried` stay experimental after 1.0, marked
   `@ApiStatus.Experimental` on the package and on every type; their Javadoc says they may change in any Lib minor
   version.
5. **Names that will age.** Done for the colour: `ConduitType.placeholderColour()` is now `baseColour()`, the body
   colour Lib draws the conduit in wherever its look uses the type's colour (the default look does), tinted by a dye
   (`ConduitLook`, `ConduitColours`); it was never tied to missing textures. Open: `StackKey.base()` returning
   `Object`, and `ItemOutput.chance` (int, hundredths of a percent) against Storage's `PatternOutput.chance` (float).
6. **Lib-internal hook in the api.** Unchanged: `OwnerSecurity.setOpsBypassSource` stays `@ApiStatus.Internal` until
   the next major bump; `CarriedItems.unregister` exists for tests, documented.

## Minecraft 1.21.1 (Lib 0.22.0)

Lib moved from Minecraft 26.1.2 to 1.21.1 (NeoForge 21.1). Lib's own api keeps its names and signatures; the
Minecraft and NeoForge types it names are 1.21.1's. Where 1.21.1 has no type that 26.1 has, the api names a stand-in
of the same simple name and shape from `dev.silencebound.maxtech.lib.shim.*`: NeoForge 26.1.2's transfer api
(`ResourceHandler`, `ItemResource`, `Transaction`, ...; vendored under LGPL-2.1-only, `lib/common/NOTICE-transfer.md`),
26.1's saving api (`ValueInput`, `ValueOutput`), GUI input events and GameTest registration. These packages are
**internal**: they are in the api jar because api signatures name them, but they are no api of their own and may
change in any minor version; a later move to 26.1 replaces them with the real types. Since Lib 0.29.0 no stable type
names one (ADR-0020): saving goes through `lib.api.save`'s `SaveInput`/`SaveOutput`, input values through
`lib.api.client.gui.input`, and the types that still name a stand-in (GUI drawing, transfer, `ItemOutput`,
`SaveViews`) are experimental. A move to 26.1 is a Lib major version. `checkApiJavadoc` and doclint skip
them (they keep upstream's Javadoc), and so do Error Prone and NullAway.

## Breaking changes in Lib 0.29.0

- `ConduitState`, `ItemSlots`, `ResourceTank`, `TransferPort`, `MachineProcess` and `RedstoneControl` save to a
  `SaveOutput` and load from a `SaveInput` instead of `ValueOutput`/`ValueInput`; `SaveViews` wraps the game's views.
- `AccentButton.dynamic` passes a `ButtonPress` to its action instead of an `InputWithModifiers`.
- `SaveFormat` and `MigrationStep` moved from the internal `lib.save` to `lib.api.save`, their view methods on the
  new types.
- `ItemOutput` is experimental.

## Breaking changes in Lib 0.9.0

- `ConduitType.createState()` returns `Optional<ConduitState>` instead of a nullable `ConduitState`.
- `CarriedItems.locate(Player, Class)` and `CarriedItemSource.locate(...)` return `Optional<CarriedSlot>` instead of a
  nullable `CarriedSlot`.
- `ConduitType.placeholderColour()` is renamed `baseColour()` (constructor parameter likewise).
- `lib.api.guide` and `lib.api.carried` are marked experimental at package level (no signature change).

## Breaking changes in Lib 0.13.0

- Lib's guide is retired (MGM item 3): `lib.guide`, `lib.client.guide`, the guide screen, keybind, book item, live
  values, recipe sync and the dev reload command are gone, and with them `Guides`, `GuideElements`, `GuideColumns`,
  `GuideLiveValues` and `GuideScreens`. `GuideConfigValues` stays (Storage's GuideME `<Config>` tag reads it). The
  client config key `guide.hotReload` is gone.

## Javadoc pass (#202, non-breaking)

Javadoc added where it was missing (record components and compact constructors, codec fields, enum constants,
threading notes on `OwnerSecurity`, `ConduitType` and `BlockInfoRequest`); a stale reference in `ConduitType`'s
constructor Javadoc to a class that no longer exists replaced; `@ApiStatus.Internal` on
`OwnerSecurity.setOpsBypassSource`. No signature changed, so no version bump.

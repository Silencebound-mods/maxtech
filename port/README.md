# MaxTech Lib for Minecraft 1.21.1 (generated backport)

Pilot of 2026-11-28, branch `port/1.21.1`, never merged into main. Main stays 26.1.2 and is the only source anyone
edits by hand; the 1.21.1 sources are **generated** from it:

```
main lib/**  --convert.py-->  port/out/lib/**   (copy + rules)
                               + port/shim/**     (Lib-owned adapters: new files only)
                               + port/override/** (whole-file replacements, only where rules can't)
port/ (own Gradle build, NeoForge 21.1.268, Java 21)  builds  port/out
```

`port/out` is never committed or edited. A fix belongs in one of: a rule (`port/rules/<package>.py`), a shim, an
override, or main itself when the 26.1 code can be written so both versions work.

## Commands

Run from the repository root (needs Python 3.9+, `-I` keeps the interpreter isolated):

```
python3 -I port/convert.py                 # regenerate port/out from this checkout's lib/
python3 -I port/convert.py --main ../other # ... from another main checkout
python3 -I port/convert.py --full          # ignore the manifest, convert everything
python3 -I port/convert.py --check         # exit 1 on warnings (stale overrides, rule ownership, shadowing shims)
(cd port && ./gradlew compileJava --continue)          # normal 1.21.1 build of the generated tree
(cd port && ./gradlew test)                            # unit tests: common's in plain JUnit, neoforge's inside FML
(cd port && ./gradlew :lib:neoforge:runGameTestServer) # GameTests (whole maxtech_lib namespace; see below)
(cd port && ./gradlew :lib:neoforge:jar)               # the jar, with the transfer api nested (NOTICE-transfer.md)
(cd port && ./gradlew :lib:neoforge:checkTransferJar)  # fails when Lib's jar and the nested one share a package
(cd port && ./gradlew :lib:neoforge:runClient)         # dev client
(cd port && ./gradlew :lib:neoforge:runData)           # 1.21.1 datagen into port/generated (see "Resources")
port/tools/errormap.sh                     # regenerate, then one javac per work package; summary on stdout
port/tools/errormap.sh --single            # ... or ONE javac over everything (faster, can hide errors)
port/tools/errormap.sh --symbols           # ... plus the most common missing symbols per area
port/tools/errormap.sh --mod storage --symbols  # Storage against the generated Lib, per area (storage-errors.md)
(cd port && ./gradlew -PwithStorage=true :storage:common:test)               # Storage's unit tests (plain JUnit)
(cd port && ./gradlew -PwithStorage=true :storage:neoforge:runGameTestServer) # Storage's GameTests (after --mod storage)
(cd port && ./gradlew -PwithStorage=true :storage:neoforge:test)             # the port's own Storage unit tests, inside FML
(cd port && ./gradlew -PwithStorage=true :storage:neoforge:runClient)         # Storage's dev client; -PquickPlay=<world>
(cd port && ./gradlew -PwithStorage=true :storage:neoforge:runData)           # Storage's 1.21.1 datagen ("Resources")
python3 -I port/convert.py --mod farms     # Lib and Farms (--mod all: Lib, Storage and Farms in one tree)
port/tools/errormap.sh --mod farms         # Farms against the generated Lib's api, per area (farms-errors.md)
(cd port && ./gradlew -PwithFarms=true :farms:common:test)                   # Farms' unit tests (plain JUnit)
(cd port && ./gradlew -PwithFarms=true :farms:neoforge:runGameTestServer)    # Farms' GameTests
(cd port && ./gradlew -PwithFarms=true :farms:neoforge:runClient)            # Farms' dev client; -PquickPlay=<world>
(cd port && ./gradlew -PwithFarms=true :farms:neoforge:runData)              # Farms' 1.21.1 datagen ("Resources")
```

`convert.py` is incremental: `port/out/.port/manifest.json` records each file's source hash, so a rerun converts only
files whose main source changed (or that a shim or override touched) and deletes outputs whose source is gone. Any
change to `convert.py`, `rules/framework.py`, `rules/core.py`, `exclude.txt`, `ownership.txt`, `--main` or `--mod` converts everything
again. Another rules module is hashed on its own (with the modules it loads by name: `storage_shared` loads `gui` and
`saving`); a change converts only the files that module's `files=` globs match, before or after the edit, so keep rules
scoped.
The result is byte-identical to `--full` (`python3 -I port/tests/test_incremental.py`). Timings: Storage (Lib plus
Storage) 163 s full, 1.3 s unchanged or one source file changed; Lib 22 s full, 0.8 s.

Storage is ported area by area (`storage-errors.md`; saving and transfer compile since step 1, everything but the
client's rendering, models and screens since step 2, screens since step 3a, models, renderers and data since step 3): `convert.py --mod storage` adds `port/out/storage` (about two
minutes instead of twenty seconds, so Lib's default stays `--mod lib`), and its Gradle projects join only with
`-PwithStorage=true`, so Lib's `compileJava` and `test` stay green.

Farms (`farms-errors.md`) is ported whole: `convert.py --mod farms` adds `port/out/farms`, and its projects join with
`-PwithFarms=true`. As on main it compiles against Lib's api only (Lib common's api jar, Lib neoforge's api source set,
Lib's GameTest shims for its GameTests), never against Storage. Switching `--mod` converts everything again, so a tree
for all three is `--mod all` (`-PwithStorage=true -PwithFarms=true`).

`:lib:neoforge:test` runs inside FML (ModDevGradle's `unitTest`, tested mod `maxtech_lib`), so tests can use the
game's registries; it also runs common's tests under `shim/transfer/bridge/legacy`, which skip themselves in common's
plain run (they need FML to bootstrap the game), and the saving shims' tests (`shim/saving`). Common's other tests run only in plain JUnit: their Platform service
(the config outline) must not replace NeoForge's inside the mod.

Gradle's `compileJava` stops at the first failing source set (common's api), so while errors remain use the error map:
it compiles all seven source sets (common api/main/test, neoforge api/main/gametest/test) and groups the errors by area,
work package and file (`port/tools/errormap.py`). By default it runs javac once per package on that package's files only
(the rest via `-sourcepath`) and counts only errors in those files, so a package's errors are not masked by another's
broken files (one javac over everything reported 75 errors for saving, about 480 compiled alone). The cost: five javac
runs, and an error in a file another package owns shows for its owner only. `--single` is the one-run view. The script
runs in Git Bash on Windows too (`python3` or `python`, `;` classpath separator, English javac messages).
`port/errors.md` is its output plus the plan.

## Layout

| path | what |
|---|---|
| `convert.py` | the generator (copy, rules, shim, override, report in `out/.port/report.txt`) |
| `rules/framework.py` | rule types: `Rename`, `ImportMove`, `Regex`, `Transform`; Java text is split into code, comments and literals so renames never touch strings |
| `rules/core.py` | rules every file needs (naming, package moves, contract moves to shims, `_` for Java 21); applied first |
| `rules/<package>.py` | one module per work package (`transfer`, `rendering`, `gui`, `saving`, `other`); applied in name order after core |
| `rules/resources.py` | rules for main's hand-written JSON (README, "Resources"); not a work package |
| `generated/lib/common/resources`, `generated/storage/common/resources` | the port's `runData` output, committed (README, "Resources") |
| `shim/lib/**` | Lib-owned adapters under `dev.silencebound.maxtech.lib.shim`, laid out like `lib/` (e.g. `shim/lib/common/src/api/java/...`) |
| `shim/.../shim/transfer/**` | NeoForge 26.1.2's transfer api, vendored and relocated (`NOTICE-transfer.md`, `tools/vendor_transfer.py`) |
| `override/lib/**`, `override/storage/**` | whole-file replacements, same paths as `lib/` and `storage/` |
| `exclude.txt` | main's files left out of the 1.21.1 build ("Left out") |
| `ownership.txt` | generated file -> work package (`errors.md`, "Ownership") |
| `projects/lib-common`, `projects/lib-neoforge` | the Gradle projects; their sources are `out/lib/<piece>/src/<set>/java` |
| `projects/storage-common`, `projects/storage-neoforge` | Storage's projects (`-PwithStorage=true`), against the generated Lib: error map, unit tests, GameTest server |
| `rules/storage_shared.py` | Lib's package-wide rules and file-scoped shim moves, rescoped to Storage (`storage-errors.md`) |
| `rules/storage_api.py` | 26.1 api moves every Storage area needs (tooltips, components, block entity data, `useItemOn`, menus) |
| `rules/storage_<area>.py` | Storage's rules per area (`storage_saving`, `storage_transfer`, `storage_network`, `storage_crafting`, `storage_logic`, `storage_tools`, `storage_other`, `storage_gametest`, `storage_gui`, `storage_client`, `storage_rendering`, `storage_datagen`, `storage_compat`); applied in name order like Lib's |
| `shim/storage/**/storage/shim/**` | Storage's own small adapters (`ItemResults`, `Remainders`, `SmithingParts`, `CodecJsonReloadListener`, `TickSlots`, `ComponentPatches`, `NameCache`); 26.1's model datagen (`shim/models`), block state models (`shim/model`), two-pass block entity renderers, submit collector and item render state (`shim/render`), step 3 |
| `projects/farms-common`, `projects/farms-neoforge` | Farms' projects (`-PwithFarms=true`), against the generated Lib's api: error map, unit tests, GameTest server, client, data run |
| `rules/farms_shared.py` | Storage's tree-wide rules (with Lib's package-wide ones), rescoped to Farms; Storage shim names become Farms' copies |
| `rules/farms_api.py`, `rules/farms_gametest.py` | Farms' own moves (content properties, fuels, sampler, GUI layer, providers; GameTest apis) |
| `shim/farms/**/farms/shim/**`, `override/farms/**` | Farms' adapters (`FuelValues`, `Remainders`) and its one override (`FarmsModelProvider`) |
| `projects/lib-neoforge` source set `gametestShim` | Lib's GameTest shims (`shim.gametest`) on their own, so Storage's GameTests see them but not Lib's GameTests |
| `gradle/libs.versions.toml` | 1.21.1 dependency versions (main's catalog stays 26.1.2) |

## Overrides

An override replaces a generated file completely, so it must notice when main's file changes. Its first line is

```
// port-override: base=<first 16 hex chars of sha256 of main's lib/... file>
```

(`shasum -a 256 lib/.../Foo.java | cut -c1-16`). convert.py warns when main's file no longer matches; re-check the
override against main's change, then update the hash. `Foo.java.port-remove` (same header) drops a generated file.
Prefer rules: an override is a second copy of the file that must be kept in step by hand.

## Rules

```python
from framework import ImportMove, Regex, Rename, Transform

RULES = [
    Rename("OldName", "NewName", files=("lib/common/src/main/java/**/Foo.java",)),
    Regex(r"\.oldCall\(", ".newCall(", files=(...)),
]
```

Scope each rule to the package's own files (`ownership.txt`); convert warns when a package rule changes another
package's file. A move every package needs goes into `core.py`, in its own small commit.

## Left out

`exclude.txt` lists main's files that convert does not copy at all (fnmatch patterns of repository paths; convert warns
when one matches nothing). Today that is Storage's compat (owner 2026-11-28: compat comes after the core port): all of
`storage/neoforge/.../compat/` (JEI, REI, AE2, RS, Curios, KubeJS, FTB Teams, CC:Tweaked and the recipe viewer glue), the GameTests
of those bridges, KubeJS's plugin list and the Curios slot datagen. `rules/storage_compat.py` drops the calls Storage's
other files make into them; main installs each bridge behind `ModList.isLoaded`, so the 1.21.1 build acts as main does
with none of those mods installed. Storage's `neoforge.mods.toml` drops their optional dependencies (KubeJS, Curios,
AE2, FTB Teams, Refined Storage) until the compat step; Lib, NeoForge and Minecraft stay.

`exclude.txt` also leaves out the client screenshot harness (`ShootClient`, `StorageScreenshotScenes`) as for Lib.
All of Storage's `neoforge/client` is in: the screens and client glue since step 3a (`rules/storage_gui.py`,
`rules/storage_client.py`), the models, block entity renderers and overlays since step 3 (`rules/storage_rendering.py`),
and the model datagen (`rules/storage_datagen.py`).

## Shims and the transfer api

Shim types that replace 26.1-only types keep 26.1's simple name and public shape (`errors.md`, "Contracts"), so code
generated from main compiles against them unchanged and the packages can work in parallel. The vendored transfer api
keeps NeoForge's LGPL-2.1-only headers plus a modification notice. It ships as its own nested jar
(`maxtech_lib-transfer`, `FMLModType: GAMELIBRARY`) with `NOTICE-transfer.md` and the LGPL-2.1 text
(`LICENSE-transfer.txt`) in its META-INF; `bridge/legacy/` is Lib's own code and stays in Lib's jar. Dev runs and
tests load it from the source sets as part of Lib, so only the built jar has the split. No package may be in both jars
(FML's module layer refuses a split package); Lib's own code next to the vendored api goes into `bridge.legacy`.
Re-vendoring (`python3 -I port/tools/vendor_transfer.py <neoforge-26.1.2.x-sources.jar>`) overwrites the hand edits
made for 1.21.1, so diff before committing one.

## Resources

Lib's datagen output comes from the port's own data run, so 1.21.1's providers write 1.21.1's formats:

```
python3 -I port/convert.py && rm -rf port/generated && (cd port && ./gradlew :lib:neoforge:runData)
```

It writes `port/generated/lib/common/resources` (committed; its `.cache` is ignored), which replaces main's 26.1
`lib/common/src/generated` in lib-common's resources. Storage's works the same way (after `convert.py --mod storage`):
`rm -rf port/generated/storage && (cd port && ./gradlew -PwithStorage=true :storage:neoforge:runData)` writes
`port/generated/storage/common/resources`, which replaces `storage/common/src/generated` in storage-common's resources;
Farms' likewise (`--mod farms` or `all`, `rm -rf port/generated/farms`, `-PwithFarms=true :farms:neoforge:runData`,
`port/generated/farms`). Rerun it when main's datagen or content changes. The JSON main
writes by hand (the GameTest data and item models) goes through `rules/resources.py`: ingredient strings become
`{"tag"}`/`{"item"}` objects, `custom_name` becomes text JSON in a string, glass item models get the translucent
render type (1.21.1 takes a block item's render type from the block's layer; children inherit it from the parent).
1.21.1 already uses the singular data folders (`recipe`, `loot_table`, `tags/item`), so no folder is renamed.

## Differences from 26.1

Where the 1.21.1 build intentionally differs from main:

- `ConduitItemModels.shell` takes an `ItemModelProvider`.
- `MenuClient` and `GuideWebExport` are removed.
- The client screenshot harness (main's `src/screenshots`, `runScreenshots`) is not ported; `LibScreenshotScenes` is
  removed.
- `MachineRecipeType.bookCategory` is dropped.
- `CraftingGridMenus` uses the non-untrusted item codec.
- GameTest environment kinds `clock_time`, `game_rules` and `timelines` are dropped.
- `neoforge.mods.toml` names the 1.21.1 lines of GuideME, Jade and FTB Teams (`rules/other.py`).
- Recipe providers keep 1.21.1's final name `Recipes`, so one data run holds one recipe provider.
- Common's tests in plain JUnit cannot bootstrap the game on NeoForge 21.1; tests that need it run in neoforge's FML test task.
- Recipe ingredients travel to clients through `shim.misc.IngredientStreamCodec`, which sends tags as tags (as 26.1
  does); 1.21.1's own codec sends a tag's items.
- GameTest mock server players come from `GameTestHelpers.makeMockServerPlayerInLevel`, which allows Jade's login
  ping on the mock connection: Jade sends it to every player without checking the channel, and NeoForge 21.1 throws
  for a payload the connection never negotiated.
- `transfer_bridge_chest` checks that a chest's moves happen at once and runs foreign-last moves on the real chest
  (`LegacyChestMoves`) instead of 26.1's rollback checks: 1.21.1 chests have no transactions.
- The GameTest server has no `--tests` filter: `-Pgametest=<namespace>` (default `maxtech_lib`) sets `neoforge.enabledGameTestNamespaces`; a `:pattern` suffix is ignored, so a whole namespace runs.
- Storage's saved data (`shim.saving.SavedDataType`, `CodecSavedData`) saves through the same codecs as on 26.1, but
  to `data/<namespace>_<path>.dat` instead of 26.1's `data/<namespace>/<path>.dat` (1.21.1 creates no subfolders), so
  a 1.21.1 world opened on 26.1 would not find it without main's `LegacySavedData`. Unlike 26.1, a file that cannot be loaded whole (codec error,
  partial result, unreadable NBT) is copied to `<file>.unreadable` before the first save over it; if the copy fails
  the data is not saved.
- `LegacySavedData` (override) is the storage's own lookup: 1.21.1 already reads and writes the
  `<namespace>_<path>.dat` file that main's version takes over on 26.1, so nothing is moved or renamed to `.migrated`
  and a later 26.1 run still finds the file. Its GameTests (Lib's `SavedDataGameTests`, Storage's
  `SavedDataLegacyGameTests`, both overrides) check a save and reload in place instead of main's take-over.
- Block entity data on items (26.1's `TypedEntityData`) is 1.21.1's `CustomData` with the type's `id`
  (`shim.misc.TypedEntityData`).
- `useItemOn` of Storage's blocks and parts returns an `ItemInteractionResult`: 26.1's `TRY_WITH_EMPTY_HAND` is
  `PASS_TO_DEFAULT_BLOCK_INTERACTION`, `PASS` is `SKIP_DEFAULT_BLOCK_INTERACTION` (`rules/storage_api.py`).
- `ComponentCopyingRecipe` (override) reads 26.1's JSON fields but ignores `show_notification`, which 1.21.1's
  shapeless recipes lack.
- Storage's compat is left out ("Left out").
- The storage bus (`PortStorage`) moves inside its network's transactions, so on a 1.21.1 handler it cannot move the
  handler last as ports do: it moves at once, counts what really moved, and `LegacyDirectJournal` undoes exactly that
  on rollback. A handler that refuses the opposite move (an insert-only slot) keeps or loses the difference, logged.
  So no dry run may reach a bus: the terminal's probe (`TerminalComfort.available`) reads the network's cached total.
- Step 2 (compile gate; `storage-errors.md` lists them with their rules): `Item.use` returns a holder of the stack in
  the hand after the use; `inventoryTick` runs on the server only, with the equipment slot read from NeoForge 21.1's
  inventory index (`TickSlots`); the logic daytime watch reads one day time, 0 in dimensions with a fixed time (26.1
  gives the End a clock of its own); the stonecutter options come in 1.21.1's stonecutter order; the goggles are an
  `Equipable` (right click swaps them onto the head) instead of 26.1's equippable component; smithing patterns read a
  recipe's slots from its serialized form (`SmithingParts`); `ByteBufCodecs.LONG` fields go as var longs; machine
  recipes report no recipe book category (as Lib's); cooking recipes take 1.21.1's book category from the result;
  loot modifiers have no priority; the showcase's structure capture ignores one block (structure void, or air for
  guide scenes); 26.1's `UPDATE_SKIP_ON_PLACE` is dropped (onPlace runs; GameTests only).
- The librarian's research notes trade is code (`shim/storage/.../neoforge/shim/ResearchTrades`, owner 2026-11-29):
  26.1's villager trades are a datapack registry that 1.21.1 lacks, so NeoForge's `VillagerTradesEvent` adds main's
  trade (5 emeralds, 4 uses, 10 XP, 0.05 discount) to the level-3 librarian trades; a datapack cannot change it.
- A port's multi-slot operation on a 1.21.1 handler without transactions (`PortDirectMoves`) is one paid operation, as
  on 26.1, but moves each slot foreign side last; if its payment fails after the moves (energy that dropped during
  them), the moves stay unpaid instead of rolling back, which the handler could not follow.
- The smithing pattern GameTests name `c:ingots/netherite` where main names `minecraft:netherite_tool_materials`:
  1.21.1's netherite recipes take the ingot itself and vanilla has no such tag yet.
- Guide scenes (`guides/.../guide/*.nbt`) are the port's own, captured from the 1.21.1 game: main's are 26.1 structure
  NBT (`exclude.txt`). After a scene changes on main, regenerate them with
  `MAXTECH_GUIDE_SCENES=write ./gradlew -PwithStorage=true :storage:neoforge:runGameTestServer` (from `port/`, after
  `convert.py --mod storage`), which writes `port/shim/storage/common/src/main/resources/.../guide/`; convert again and
  rerun without it to check.

- Step 3a: a display text past 24 lines is refused at save ("too long") rather than while typing (1.21.1's
  `MultiLineEditBox` has no line limit); 26.1's `nextStratum` is a z offset of 200 for the rest of the frame; a
  container screen's contents pass also draws the carried item (26.1 draws it after), so a device flyout covers it.
- Step 3 (models, renderers, data): Storage's code-built models are 26.1-shaped block state models drawn as NeoForge
  21.1 baked models (`shim/model/PortBakedModel`): the parts are collected once per block when meshing asks for its
  model data, and a part keeps its quads by chunk layer, picked per quad from the sprite's pixels as on 26.1; 1.21.1
  shares no meshes, so geometry keys and material flags are not asked. The block breaking overlay of a code-built
  model collects its parts without the neighbours (a controller or CPU block shows its lone face). Block entity
  renderers run 26.1's extract and submit passes in 1.21.1's one `render` call, and the cable mode marks and display
  parts draw at `RenderLevelStageEvent.Stage.AFTER_PARTICLES`, as Lib's overlays, each submission drawn at once. In
  datagen a model's render type is one per model, picked from all its textures (26.1 picks it per quad), element and
  face `light_emission` is NeoForge's block and sky emissivity, item model definitions are `models/item` files (a
  tinted one bakes its colours), and the machine recipes run as their own provider ("Storage machine recipes") since
  1.21.1 names every recipe provider "Recipes"; the two loot modifier providers are one, since 1.21.1 lists all of a
  run's modifiers in one file.
- The sensor's built-in furnace reader reads 1.21.1's `BurnTime`, `CookTime` and `CookTimeTotal`. 1.21.1 does not
  save a furnace's fuel total, so the sensor adds the live `litDuration` to the data it reads, under 26.1's name
  `lit_total_time` (`shim/FurnaceData`, made public by Storage's access transformer, `META-INF/accesstransformer.cfg`
  in Storage's neoforge resources, declared in its `neoforge.mods.toml`).
- Storage's GameTest teardown clears each block entity's contents (`Clearable.tryClear`) before removing it: 1.21.1
  has no flag that keeps a vanilla barrel or chest from dropping them, and its GameTest server never clears a finished
  test's area, so the drops lay next to later tests (`rules/storage_gametest.py`).
- GuideME 21.1 has no website export, so `guide_guideme_web` is dropped; the texture unit tests (main's generators
  against main's textures) run on main only.
- The display settings screen's preview draws straight into the screen inside its bounds (overrides
  `DisplayPreviewRenderer`, `DisplayPreviewState`; registered by `shim/DisplayPreviewClient` with Lib's gui shim
  drawers), as Lib's faces preview: 1.21.1 has no picture-in-picture renderers.
- Lib's rich tooltips: 1.21.1 has no tooltip styles, so a themed tooltip gets transparent colours in
  `RenderTooltipEvent.Color` and the accent frame is drawn there at the tooltip's depth (override `TooltipClient`);
  rows get the tooltip's width from `shim TooltipWidths`, as 1.21.1's `renderImage` gets none.
- Lib's machine recipes reach recipe viewers from the client's recipe manager (`RecipesUpdatedEvent`): 1.21.1 sends
  every recipe to clients, so `MachineRecipeSync` is removed. Lib's JEI plugin is left out (`exclude.txt`).
- Storage's template editor box is built on 1.21.1's `AbstractScrollWidget` (override `TemplateEditBox`): no IME
  pre-edit, no I-beam pointer, and a double click places the cursor instead of selecting the word.
- The full-block display's recipe is Storage's component copying recipe with a material (1.21.1 has no transmute
  recipes; override `ComponentCopyingRecipe`), without the recipe's unlock advancement.
- Farms' media are drawn through NeoForge 21.1's client fluid type extensions (override `NutrientClientSetup`); the
  sampler's item is the tablet with the flat icon in the GUI (`separate_transforms`), and its first-person screen
  overlay (26.1's special item model) is drawn by the item's custom renderer, which the baked item model asks for
  in the two first-person contexts only (override `SamplerScreenRenderer`). Its scan payload
  takes its client handler through `shim ClientPayloads`.
- Farms' sampler upgrade recipe (override `SamplerUpgradeRecipe`) has no recipe displays: 1.21.1's custom recipes have
  none, so recipe viewers show no upgrade recipes. Danger class tag overrides are dropped on 1.21.1's one
  `TagsUpdatedEvent` (26.1 has one event per cause). Hand-written `pack.mcmeta` files (Farms' GameTest pack, Storage's
  still-effects resource pack) get 1.21.1's single `pack_format` (`rules/resources.py`).
- Farms: the lab hub's fuels come from NeoForge 21.1's burn time hook (`getBurnTime(RecipeType)`: item override and
  the furnace fuel data map), which all levels share; 26.1 asks the level's fuel table (`shim/farms/.../FuelValues`).
  A change of the sampler's charge alone does not replay the equip animation, through NeoForge's
  `shouldCauseReequipAnimation` instead of 26.1's `ignoreSwapAnimation`. Farms' model datagen is NeoForge 21.1's
  block state and item model providers (override `FarmsModelProvider`); item model definitions are `models/item`. The
  screenshot scenes (`FarmsScreenshotScenes`) are left out with the harness.

## Versions

NeoForge 21.1.268, GuideME 21.1.22, Jade 15.10.6, KubeJS 2101.7.2, FTB Teams 2101.1.12, JSpecify 1.0.0 (compile
only; 26.1 brings it with Minecraft). Error Prone, NullAway, Spotless and `-Werror` are off here: the code is checked
on main, and the generated copy would only repeat those findings. The jar's version is main's `lib_version` plus
`+mc1.21.1`.

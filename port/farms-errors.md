# Error map: Farms on 1.21.1

State of 2026-11-29, branch `port/1.21.1-farms` (main merged in up to #112). Farms (`maxtech_farms`, 60 Java files)
builds on Lib's api only, as on main: `projects/farms-common` compiles against Lib common's api jar (`modApi`),
`projects/farms-neoforge` against that and Lib neoforge's api source set, plus Lib's GameTest shims for the GameTests.
No Storage dependency. Measured with `port/tools/errormap.sh --mod farms` (per area, own files only).

| step | errors | files with errors |
|---|---|---|
| core rules only (`convert.py --mod farms` before any Farms rule) | 182 | 21 of 60 |
| `exclude.txt` (screenshot scenes) and `rules/farms_shared.py` | 68 | 11 of 59 |
| `rules/farms_api.py`, `rules/farms_gametest.py`, two shims, one override | **0** | 0 of 62 |

- `rules/farms_shared.py`: every Storage rule scoped to a whole source tree (`storage/**`, `storage/*/src/main/java/**`,
  Storage's GameTests), rescoped to `farms/`; that includes Lib's package-wide gui and saving rules, which reach Storage
  through `storage_shared`. A copied rule that names a Storage shim names Farms' copy (`shim/farms/.../farms/shim`).
- `rules/farms_api.py`: content properties (`setId`, `useBlockDescriptionPrefix`, `ignoreSwapAnimation`), fuels,
  the sampler (`UseAnim`, `canInteractWithEntity`, the entity type's tag, no re-equip on a charge change), the GUI layer,
  the recipe and tag providers. `rules/farms_gametest.py`: the zombie's package, spawn reasons, `InteractionResult.PASS`,
  NBT key and string reads.
- Shims (`shim/farms/common/.../farms/shim`): `FuelValues` (26.1's per-level fuel table; on 1.21.1 one shared stand-in
  over NeoForge's `getBurnTime(RecipeType)`) and `Remainders` (as Storage's).
- Override: `FarmsModelProvider` (26.1's `ModelProvider` is NeoForge 21.1's block state and item model providers).

Farms' own data run (`:farms:neoforge:runData`, `-PwithFarms=true`) writes `port/generated/farms` (21 files): main's
lang, lab tube item model, loot tables and tags byte for byte; recipes in 1.21.1's ingredient form; item model
definitions become `models/item`.

Tests on 1.21.1: Farms' unit tests 20 of 20, GameTests 71 of 71 (main's set without the screenshot scenes).

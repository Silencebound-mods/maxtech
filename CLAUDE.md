# CLAUDE.md — MaxTech Storage

Two NeoForge mods for Minecraft 1.21.1 (NeoForge 21.1.268, Java 21): **MaxTech Storage** (`maxtech_storage`, `storage/`) and the library it
builds on, **MaxTech Lib** (`maxtech_lib`, `lib/`). Each is split into `common` (game logic) and `neoforge` (the
`Platform` implementation and loader glue). Requirements: `PRD.md` and `storage/PRD.md`. How mechanics and blocks
should play and look: `docs/design-principles.md`. Mod rules: `storage/CLAUDE.md`, `lib/CLAUDE.md`. How we work (risk
tiers, review, agents, CI): `docs/workflow.md`. Packages: `dev.silencebound.maxtech.lib` and
`dev.silencebound.maxtech.storage`; public api under `.api`; compat under `<mod>.compat.<modid>`.
**MaxTech Farms** (`maxtech_farms`, `farms/`, package `dev.silencebound.maxtech.farms`) is in development (FM1) and
builds on Lib's public api only; its rules: `farms/CLAUDE.md`.

## Commands

```
./gradlew :lib:common:build :lib:neoforge:build :storage:common:build :storage:neoforge:build   # normal check
./gradlew :storage:neoforge:runGameTestServer -Pgametest='maxtech_storage:foo_*'   # only your tests while iterating
./gradlew :storage:neoforge:runData              # datagen (same for lib); commit the generated files
./gradlew :storage:neoforge:runClient            # dev client; /maxtech showcase (menu, K) or /maxtech_storage showcase <station>
./gradlew :storage:neoforge:runSuiteClient       # dev client with Storage and Farms together (runSuiteServer: server)
./gradlew spotlessApply                          # format before committing
scripts/soak.sh [minutes]                        # local only: big base on the dev server, tick time and heap report
scripts/modpack-smoke.sh [--rei] [--gametests]   # local only: Lib, Storage, Farms and every optional mod on one server
scripts/pr.sh merge <pr>                         # wait for green CI and squash-merge (run in the background)
```

Optional mods join the dev runs only with their flag: `-PwithAe2`, `-PwithRs`, `-PwithRei`, `-PwithEmi`, `-PwithCurios`, `-PwithPolymorph`,
`-PwithKubeJs` (GameTests too: `-Pgametest='maxtech_storage:kubejs_*'`), `-PwithFtbQuests` (with FTB Teams; never GameTests), `-PwithCc`,
`-PwithMekanism`, `-PwithCreate`, `-PwithArs`, `-PwithThaumaturge` and the machine-recipe mods (`-PwithFarmersDelight`,
`-PwithModernIndustrialization` and the others in `storage/neoforge/build.gradle.kts`), each `=true`; `scripts/modpack-smoke.sh` sets them
all. `-PwithFtbChunks` and `runScreenshots` are not on 1.21.1 yet. `-PwriteSaveFixture=true` rewrites the save fixture (only for a
deliberate breaking save change, `docs/workflow.md`); `-Psoak=<minutes>` is `scripts/soak.sh`'s. `-Pgametest`
takes a comma list of `<namespace>[:<glob>]` (`maxtech_storage:ae2_*,maxtech_storage:showcase_bridge_ae2`); a bare
namespace runs all its tests.

## Facts that bite

- Main is Minecraft 1.21.1 / NeoForge 21.1.268 / Java 21. The code was written for 26.1.2 first; internal `shim`
  packages keep the 26.1 names (the vendored transfer api is a nested LGPL-2.1 jar). New code may call shim names; never
  put new logic in a shim (details in the skill). Never trust memory for APIs. Order of truth: the NeoForge 21.1.268
  sources jars in the Gradle cache, `~/mc-reference/Documentation` (`versioned_docs/version-1.21.1`), the
  `neoforge-1-21-1` skill (search it with `rg`, don't read it whole; most entries are 26.1.2 facts, marked as such),
  web docs. `~/mc-reference/NeoForge` is on `26.1.x`, not 1.21.1. Record what you verify in `SKILL.md` or
  `storage-facts.md` in the same PR.
- `common` may import only NeoForge's `fluids`, `capabilities` and `model.data` (`client.model.data` on 21.1) and the
  transfer api, which on 1.21.1 is the vendored `lib.shim.transfer`; everything else goes through `Platform`. Rendering
  only through Blaze3D/vanilla APIs, never raw GL. Target is 1.21.1; no 26.1 or later APIs except through the shims.
- Error Prone and NullAway fail the build. Fix findings; suppress only a real false positive, with a one-line reason.
  Everything is non-null unless `@Nullable`; api methods return `Optional` or empty, not null.

## Rules that catch real bugs

- **Performance (PRD §8.1):** no tickers on cables or idle devices; work runs on the network's scheduler and sleeps
  until an event. No `getCapability`/`getBlockEntity` per tick (use caches). Hot paths: no streams, lambdas, boxing or
  new collections. Keep the `perf_*` GameTests in budget on a quiet machine (CI only warns on them); never loosen a
  budget or disable a test to make one pass.
- **Never dupe or lose items:** every move runs in a NeoForge transfer transaction against the real handler and counts
  only what actually moved. Storage's cells are the source of truth; caches are views.
- **Networks:** cables are Lib conduits (one `ConduitType` per block, no BER, never tick). Graphs are topology only and
  rebuilt lazily; respect `networks.unloadedChunkMode` and anchors.
- **Optional mods:** compat code only under `compat.<modid>`, loaded behind `ModList.isLoaded`; Storage must run with
  Lib alone (GuideME is bundled inside the Lib jar, not an optional mod).
- **Data and config:** use datagen for JSON; all player-facing text via lang keys; recipe inputs use `c:` tags; balance
  numbers come from config with defaults in both preset JSONs (`<mod>/common/src/main/resources/<modid>/presets/`).
  Blocks drop with their contents and settings.
- **Api:** public types in `src/api` need Javadoc (purpose, threading, null/empty). An api change bumps the mod's
  version and is called out in the PR.
- **Tests:** JUnit for pure logic, GameTests for level behaviour; a bug fix adds a regression test. A new test must fail
  once when you break the code it covers.

## More mods in this repository

All of the owner's MaxTech mods live here, each as `<mod>/common` and `<mod>/neoforge` with its own version line and
changelog (owner 2026-11-24). The archived monorepo grew into a feature-bloated mess, so:

- A mod gets a folder only when work on it starts. No placeholders or half-started mods; concepts stay in the notes.
- Mods use each other only through Lib's api, never another mod's internals.
- Shelving a mod means deleting it from `main`; git history keeps the code.
- One active mod besides Lib at a time, until it has shipped.

## Written output

- Never write the owner's real name; the public identity is Silencebound. Claude Code's attribution lines in commits
  and PRs are fine (owner 2026-11-25).
- Commits: Conventional Commits, scope `storage`/`lib`/area. The subject says what changed in plain words, about 50
  characters (`fix(storage): keep unknown fluids in interfaces`), no "and", no period. A body only when the why isn't
  obvious from the subject, one to three short lines.
- PR descriptions: one to three short sentences on what was wrong or what is new, plus `Fixes #N` when there is an
  issue. Don't restate the diff, list files or tests, or summarise at the end. Examples and words to avoid: the
  `pr-flow` skill's "Writing commits and PRs".
- Docs and comments: plain, factual, explain why, no marketing or filler.
- Formatting: Spotless (Eclipse, 4 spaces, 120 columns). Don't reformat files you didn't change.

## Milestones and private notes

Milestone pages, item state files, release docs and machine setup live in the owner's private notes, not in this
repository; `CLAUDE.local.md` (ignored, per checkout) imports their index with the current milestone. "The milestone
notes" in skills, agents and docs means that folder. Without `CLAUDE.local.md` there are no milestone notes: ask the
owner instead of guessing.

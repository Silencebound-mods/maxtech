# Design principles

How MaxTech mods should play and look. The PRD says what to build and the technical rules (performance, multiplayer,
compat); this page is what a new mechanic, block or screen is checked against before it is designed in detail. Each
rule comes from a design decision; when one gets in the way, ask the owner instead of working around it.

## Gameplay

1. **Our own mechanics.** Before a mechanic goes into a concept, check whether it maps onto an existing block or system
   in AE2, ExtendedAE or Refined Storage. Bridges and compat are welcome; copies of their mechanics are not (a seed
   loop, a growth accelerator and a crystal-repair machine were each dropped for this).
2. **No conditional gates.** No moon phase, weather, lightning or time-of-day requirements. A player can plan around
   every mechanic without waiting for luck.
3. **Meaningful inputs.** Consuming materials is fine; cheap filler like cobblestone is not. Inputs come from something
   the player found or built, the way certus quartz comes from geodes.
4. **Renewable with upkeep.** Materials stay renewable, through care (degrading sources, fusing them back to full)
   rather than through infinite free loops.
5. **Size earns output.** A bigger machine or multiblock gives clearly more than a smaller one. The compact block comes
   first; the multiblock is the upgrade.
6. **Not punishing.** Mistakes cost time, not progress: nothing explodes, voids items or wipes a setup.
7. **Pack-friendly.** Normal world-gen features with config, `c:` tags for recipe inputs, every balance number in config.
   No dependency on or hard integration with mods whose licence doesn't allow it (all-rights-reserved mods get
   capability-level compat only).

## Look

8. **One block family.** Shared casing, accents per tier, symmetric layouts. A controller is a recessed face set into
   the casing, not a separate glowing cube.
9. **Multiblocks form visibly.** Each has an unformed and a formed look; formed walls join with connected textures and
   lit seams, so a structure reads as one machine.
10. **Calm motion.** Animation where it helps, decided per block; large rooms of machines stay calm.
11. **No z-fighting.** Two faces that lie in one plane and look different (another texture, or another colour on a
    tinted or untextured quad) must be separated or culled: move one a sub-pixel apart (as the gel vat's collar and
    floor plate do) or drop the hidden one. Every mod's `BlockModelOverlapTest` checks its generated block models, and
    each block entity renderer has a test that records what it draws (Lib's `ModelFaces`, `Faces` and
    `RecordingBuffers`). An overlap that is meant, such as an ore's overlay on its base, is allowed in that test with
    `Faces.allow` or `Faces.allowKeys` for that one model or renderer and a one-line reason; an allow that no longer
    matches fails, so none goes stale.
12. **Short text.** Guide pages short and to the point, like AE2's; tooltips one or two lines; every string through lang
    keys.

## Scope

13. **No bloat.** One active mod besides Lib at a time, no placeholder content, and concepts stay out of the repository
    until work on them starts (`CLAUDE.md`, "More mods in this repository").

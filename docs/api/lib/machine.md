# `lib.api.machine`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.machine`** | Building blocks composed into a mod's own machine block entity (ADR-0019); no base block entity. Experimental until Farms ships. | experimental |
| `MachineProcess`, `MachineStatus` | The machine loop: `builder(type)` with `items(slots, firstInput, firstOutput)`, `inputTank`, `outputTank`, `energy(consumer)`, `redstone`, `tasks`, `onStatus`, `onChange`, `recipeAdjuster` (config-driven amounts, duration and energy; Lib 0.20.0); one sleeping `ScheduledTask` (the level's machine group by default) that finds the recipe, pays its energy per tick and finishes a run in one transaction, all or nothing; saves progress, recipe id and mode. `MachineStatus` (idle, running, no recipe, no energy, output full, off by redstone) is a `MenuStatus`. `MachineProcessFactory` is Lib's (`@ApiStatus.Internal`). How to wire one: `docs/api/machine-process.md`. | experimental |
| `RedstoneMode`, `RedstoneControl`, `PulseOverflow` | Ignore, with signal, without signal or pulse (one run per rising edge, for hosts built with pulses; `tryStartRun`/`runEnded` gate the runs, edges during a run dropped or queued up to 64); the control reads the signal on neighbour updates and wakes the process. | experimental |

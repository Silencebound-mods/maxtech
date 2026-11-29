# `lib.neoforge.api.perf`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.neoforge.api.perf`** | Perf GameTest budgets for every mod, in the NeoForge api since Lib 0.19.0 (was the internal `lib.neoforge.perf`), so addons on the api jars (Farms) write `perf_*` tests too. | experimental |
| `PerfBudget` | Checks a measurement against its budget: `measureUnder` (within one call), `measureTicks` (over ticks), `measureTicksOnce` (no retry); one retry over budget, skipped on a busy machine, only a warning under `MAXTECH_PERF_BUDGETS_WARN=true` (CI). | experimental |
| `PerfBudget.TickMeasurement` | One measurement over ticks: `start`, `tick`, `finish`; `of(start, tick, finish)` from three lambdas. | experimental |

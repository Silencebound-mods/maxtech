# `lib.api.team`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.team`** | Team ids for players from pluggable team mod sources, for counting and grouping by team; a player alone is a team of their own. Access checks stay in `lib.api.security`. Since Lib 0.25.0. | experimental |
| `Teams` | Source registry with priorities (highest first, then registration order), `teamOf`, `sharedTeam`, `soloTeam` (version 8, never a player's UUID), change listeners. | experimental |
| `TeamSource` | A team mod's player-to-team lookup (FTB Teams built in). | experimental |
| `TeamListener` | Told when a player's team changed. | experimental |

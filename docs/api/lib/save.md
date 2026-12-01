# `lib.api.save`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.save`** | Saving views for api `save`/`load` methods, and save versions (ADR-0020, Lib 0.29.0). The views are stable, the rest experimental. | stable / experimental |
| `SaveInput`, `SaveOutput` | Read-only and write-only views of saved data, shaped like 26.1's `ValueInput`/`ValueOutput`: values, codecs, children, lists. What `ConduitState`, `ItemSlots`, `ResourceTank`, `TransferPort`, `MachineProcess` and `RedstoneControl` save to and load from. | stable |
| `SaveViews` | `input`/`output` over the game's views (on 1.21.1 Lib's stand-ins), `unwrap` back. Its parameter types change at a move to 26.1. | experimental |
| `SaveFormat`, `MigrationStep` | A saved format's version and the steps that migrate older saves; codec wrapping; stamps never go down. Moved from the internal `lib.save` in Lib 0.29.0. | experimental |

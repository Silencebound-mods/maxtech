# ADR-0020: Shim types and the api contract

Date: 2026-12-01
Status: Accepted

## Context

Lib's code was written for Minecraft 26.1.2 and runs on 1.21.1. Where 1.21.1 lacks a 26.1 type, Lib uses a stand-in
of the same name and shape from the internal `lib.shim.*` packages (saving views, GUI input events, drawing, the
vendored NeoForge transfer api, a few codecs). They sit in the api jar because api signatures name them, so the stable
api named internal types: `ConduitState.save(ValueOutput)` would have frozen a stand-in at 1.0, or broken when Lib
moves to 26.1. The 1.0 api plan (Q6, owner 2026-11-30) decided how far the api may name them.

## Options considered

1. **Own wrapper types for everything.** Nothing names a shim, but the drawing wrappers would lag vanilla's GUI
   classes, and the work is large.
2. **Freeze the shim names as api.** Cheap now; the names live forever and a 26.1 move has to keep them.
3. **Wrap saving and input only.** The two small surfaces mod code writes against get Lib's own types; GUI drawing
   stays experimental; the transfer types are documented as vendored NeoForge api.
4. **Nothing stable names a shim type.** Types that still name one become experimental.

## Decision

Options 3 and 4 together (owner, 2026-11-30):

- Saving goes through `lib.api.save.SaveInput` and `SaveOutput`, stable, shaped like 26.1's `ValueInput` and
  `ValueOutput`. Every api `save`/`load` method takes them (`ConduitState`, `ItemSlots`, `ResourceTank`,
  `TransferPort`, `MachineProcess`, `RedstoneControl`). `SaveViews` (experimental) makes them over the game's views and
  unwraps them; on 1.21.1 those are the shim types, on 26.1 the real ones. Save versions (`SaveFormat`,
  `MigrationStep`) moved into `lib.api.save` as experimental (Lib 0.29.0).
- Input values the api hands to mod code are records in `lib.api.client.gui.input` (`ButtonPress`). The widgets'
  overrides of their base classes' input methods keep the game's event types: they belong to the drawing classes.
- GUI drawing (`lib.api.client.gui`, built on the shim's `GuiGraphicsExtractor` and widget bases) stays experimental.
- The transfer api types (`ResourceHandler`, `Transaction`, `ItemResource`, ...) are NeoForge 26.1's transfer api,
  vendored under LGPL-2.1; the api packages that name them (`transfer`, `inventory`, `energy`, `resource`'s kind types)
  are experimental.
- A stable type that still names a shim type becomes experimental: `ItemOutput` (its `ItemStackTemplate`).
  `ItemInput` uses a shim codec inside only and stays stable.
- A move to Minecraft 26.1 or later is a Lib major version (decision 8).

## Consequences

- Mods implementing an api `save`/`load` change their signature once; callers wrap the game's view with `SaveViews`.
  Code that hands the view on to something taking the game's type unwraps it again (`SaveViews.unwrap`).
- The 26.1 port changes `SaveViews`' parameter types and `ItemOutput`, both experimental; the stable save views stay.
- `scripts/api-counts.py` labels per type; a stable type importing a `lib.shim` type is a review finding.

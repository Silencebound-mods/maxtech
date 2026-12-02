# `lib.api.resource`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.resource`** | Item and fluid keys with components, interned by networks; resource types for holders of any type (ADR-0017). | stable |
| `StackKey` | Sealed key type with codecs; `Kind`. Deprecated since Lib 0.27.0: use `StoredKey` with `ResourceTypes.ITEM`/`FLUID`; kept for old saves and addons, removed at the next breaking Lib release. | stable, deprecated |
| `ItemKey` | Item plus component patch, never air. | stable |
| `FluidKey` | Fluid plus component patch, never empty. | stable |
| `ResourceType`, `ResourceTypes` | A type of resource (id, codecs, draw base, amount unit) and the registry of types, filled during mod construction and frozen at Lib's common setup; `register` with a `MapCodec` saves the key's fields next to `kind`, with a `Codec` under `value`; built-in `ITEM`, `FLUID`, `ENERGY`; lookup by id or session index (ADR-0017, Lib 0.15.0). `freeze` is Lib's (`@ApiStatus.Internal`). | experimental |
| `StoredKey` | A key of any type with its type; save codec on `kind`, `CLIENTBOUND_STREAM_CODEC` that lets a client skip types it lacks, and `SERVERBOUND_STREAM_CODEC` for keys clients send, which refuses unknown resources. | experimental |
| `UnknownResource` | A saved resource of a type no loaded mod registers, kept and saved back unchanged. | experimental |
| `ResourceTags` | How a type's tag id becomes a test of its keys, registered per type during mod construction (Lib's for items and fluids); port filters and recipe tank inputs share it, `PortFilter.registerTags` delegates to it. | experimental |
| `AmountUnit`, `EnergyKey` | How a type's amounts are counted and shown (items, mB, MU); the one key of energy. | experimental |

# `lib.api.filter`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.filter`** | Filters players edit slot by slot (Lib 0.21.0). | experimental |
| `SlotFilter<K>` | Ghost slots naming one key of a `ResourceType` each and tag slots naming one tag each, in a fixed shape (at most 54 and 27), with allow or deny (`PortFilter.Mode`) and a components flag (off by default: a ghost slot matches every variant of its item or fluid). `empty(kind, slots, tags)` and `items(slots, tags)` start as an empty deny filter, which passes everything; `test(key)` allocates nothing. Immutable `with...` edits return the same instance when nothing changes. `codec(kind, slots, tags)` saves and always loads that shape, keeping saved keys that no longer load (`isUnknown`); `streamCodec` sends it to clients. Lib's menu toolkit edits one (`MenuDefinition.Builder.filter`, `Layout.filter`). | experimental |

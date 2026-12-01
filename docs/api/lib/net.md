# `lib.api.net`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.net`** | Play-phase custom payloads through Lib, over the internal `Platform.network()` (Lib 0.29.0). Storage's and Farms' packets move onto it in later PRs. | experimental |
| `Payloads` | `registerToClient`/`registerToServer(modId, type, codec, handler)` during mod construction (the mod's version is the channel version); `sendToPlayer`, `sendToServer`, `sendToTrackingChunk`. Handlers run on the receiving side's main thread. `setBackend` and `Backend` are Lib's (`@ApiStatus.Internal`). | experimental |

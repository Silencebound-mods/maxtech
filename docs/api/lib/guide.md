# `lib.api.guide`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.guide`** | What stays of Lib's guide, retired in Lib 0.13.0 (MGM item 3; GuideME draws guides now): config values by path. `Guides`, `GuideElements`, `GuideColumns`, `GuideLiveValues` and `GuideScreens` are removed. | experimental |
| `GuideConfigValues` | A mod's config values by dotted path, for a guide's `<Config>` tag (Storage's GuideME extension). | experimental |
| **`lib.neoforge.api.guide`** | NeoForge-side guide registration. | experimental |
| `Guides` | `Guides.register(modId)` declares the mod's GuideME guide `<modid>:guide` with Lib's `<Config>` tag; an item implementing `lib.api.guide.GuideBook` opens it. Names no GuideME type. | experimental |

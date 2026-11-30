# `lib.api.upgrade`

Part of the [Lib api inventory](../lib-1.0.md); labels as defined there.

| Package / type | Purpose | Label |
|---|---|---|
| **`lib.api.upgrade`** | Upgrade cards and upgrade slots, one way for every MaxTech mod (Lib 0.26.0, owner 2026-11-30). First user: Farms' gel vat. | experimental |
| `UpgradeKind` | What an upgrade changes: tiers 1 to `maxTier`, each tier's value from a function that reads the mod's config, how cards stack and an optional cap. `bonusAbove(neutral)`: each card adds its value above the neutral value (two 250 % cards with neutral 100 give 400 %). `sum(neutral)`: the cards' values add up, each at least the neutral value (batch x4 + x4 = 8). No card gives the neutral value; the total is at most `cap` and saturates. `describe(value)` gives the line for a card or a total. `contribution`/`total` are the pure stacking rule; `totalOf(values...)` is for tests and previews. Compared by identity; any thread. | experimental |
| `UpgradeCard` | Implemented by a card's `Item` class: its kind and tier. Defaults: `upgradeValue()` from the kind, `appendUpgradeTooltip(TooltipBuilder)` adds the kind's line. | experimental |
| `UpgradeSlots` | A block entity's upgrade slots: a run of slots in its `ItemSlots`, read through an `UpgradeSlots.Spec` (slot count, accepted kinds up to a tier, an item filter, the config generation it follows). `Spec.accepts` is the slots' input filter; `Spec.over(slots, first)` makes the view. `total(kind)` and `cards(kind)` read a cache, summed again only after `invalidate()` (slot change, load) or a change of the config generation, so a read per tick or per roll allocates and sums nothing. A slot counts as one card whatever its stack size. `appendTotals(TooltipBuilder)` adds a line per kind with cards. Server thread. | experimental |

Not moved yet (owner 2026-11-30: they stay as they are for now):

- Farms' sampler upgrades (`SamplerUpgrades`, `UpgradeItem`) are no slots but data components on the sampler item set by
  a crafting recipe, and only the higher tier applies (no stacking). Moving them would need a kind per upgrade with a
  "highest tier wins" rule (the api only adds), and an item-held variant of `UpgradeSlots` that reads components
  instead of `ItemSlots`; the saved component values would stay.
- Storage's controller cards (`controller.card`: batch, efficiency, surge) sit in a `SimpleContainer`
  (`ControllerCards`, saved under `cards`) whose usable slot count follows the multiblock's size, with a most-cards
  limit per kind, and `ClusterStats` turns the counts into numbers. Moving them would need `UpgradeSlots` over a
  `Container` or a variable usable count (or `ControllerCards` on `ItemSlots` with a save migration), a per-kind card
  limit in `Spec`, `CardKind` as `UpgradeKind`s with the cluster's numbers as values, and GameTests that pin the
  controller's numbers before and after, as the gel vat's are.

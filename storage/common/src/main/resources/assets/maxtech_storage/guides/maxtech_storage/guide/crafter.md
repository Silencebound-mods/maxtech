---
navigation:
  title: Crafter
  icon: maxtech_storage:crafter
  position: 106
item_ids:
  - maxtech_storage:crafter
---

# Crafter

A <ItemLink id="maxtech_storage:crafter" /> crafts the crafting-table, stonecutter and smithing recipes of the
network's [Recipe Book](recipe_library.md). It has no pattern slots: any Crafter on the network can run any such
recipe, and the item it crafts turns behind its glass.

<RecipeFor id="maxtech_storage:crafter" />

- Each Crafter runs <Config key="crafting.crafterCraftsAtOnce" /> crafts at once; more Crafters craft more in
  parallel. Each speed card in its upgrades tab multiplies that by
  <Config key="crafting.crafterSpeedCards.multiplier" />. A step's crafts go to idle Crafters first, then the least busy.
- Each craft costs <Config key="crafting.crafterEnergyPerCraft" unit="MU" />.
- Its label is its group: a recipe meant for a labelled group runs only on Crafters with that label. Recipes for any
  Crafter run on every one.
- Its screen shows whether it is idle, busy or stuck, and why. A recipe the game no longer makes the same way (a
  datapack changed it) is refused and tried again a few seconds later.
- Needs the Interface [research](research.md), like an interface working machines.
- Broken, it drops with its cards and the results it still holds; the job crafts those again.

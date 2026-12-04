---
navigation:
  title: Sharing Recipes
  icon: maxtech_storage:recipe_data
  position: 107
item_ids:
  - maxtech_storage:recipe_data
---

# Sharing Recipes

<ItemLink id="maxtech_storage:recipe_data" /> carries recipes from one [Recipe Library](recipe_library.md) to another.

- In the Recipe Book ([Encoding Terminal](encoding_terminal.md)), tick the box of each manual or recorded recipe to copy. The box above the list
  selects every such recipe the search and filter show, or clears them.
- Open the library core, put the recipe data in the Share slot and press **Copy selected**. It holds up to 2,048
  recipes and replaces what it held before.
- At another library core, **Import** adds its recipes with their switches and priorities. Recipes the book already
  holds are skipped; a full book takes what fits.

The item keeps its recipes after an import, so one copy serves any number of libraries.

The recipes are kept in the world's save, not in the item, so the item works only in the world it was written in. A
world keeps the recipes of up to 64 items (config `crafting.recipeLibrary.recipeDataEntries`); past that, the item
written or imported from longest ago loses its recipes and shows **No data** at a library core.

Recipe data split from a stack or copied in creative shares its recipes with the original: copying onto one of them
changes both. Use a blank recipe data for a separate set.

<RecipeFor id="maxtech_storage:recipe_data" />

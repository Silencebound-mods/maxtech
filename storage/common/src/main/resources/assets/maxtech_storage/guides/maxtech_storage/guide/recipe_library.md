---
navigation:
  title: Recipe Library
  icon: maxtech_storage:recipe_library_core
  position: 105
item_ids:
  - maxtech_storage:recipe_library_core
  - maxtech_storage:recipe_library_shelf
  - maxtech_storage:recipe_memory_1
  - maxtech_storage:recipe_memory_2
  - maxtech_storage:recipe_memory_3
  - maxtech_storage:recipe_memory_4
---

# Recipe Library

The Recipe Library holds the network's Recipe Book. Put a <ItemLink id="maxtech_storage:recipe_library_core" /> on the
network and library shelves against it, in any shape; shelves touching shelves join too.

- Each shelf takes four recipe memories. Use a shelf with memory to put it in, use it empty-handed to open its slots,
  sneak-use it empty-handed to take the last memory out.
- The book holds as many recipes as the memory adds up to: 32, 128, 512 and 2,048 per tier by default.
- Memory cannot be taken out while the book would then hold more than it can. A broken shelf drops its memory but the
  book keeps every recipe; it takes no new ones until there is room again.
- One library per network: a second core does nothing. Two cores touching the same shelves both stop.
- Breaking the core keeps the book: the core's item brings it back.
- Use the core to see the book's size and memory, and to [share recipes](recipe_data.md) with recipe data.

Workers run the book's recipes: an [interface](interface.md) facing a machine, a [Crafter](crafter.md) for
crafting-table recipes, and a [generator provider](pattern_providers.md) for recipes without inputs.

<RecipeFor id="maxtech_storage:recipe_library_core" />

<RecipeFor id="maxtech_storage:recipe_library_shelf" />

<RecipeFor id="maxtech_storage:recipe_memory_1" />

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
  - maxtech_storage:generator_provider
---

# Recipe Library

The Recipe Library holds the network's Recipe Book, the recipes autocrafting uses. Put a
<ItemLink id="maxtech_storage:recipe_library_core" /> on the network and library shelves against it, in any shape;
shelves touching shelves join too.

<GameScene zoom="3" interactive={true}>
<ImportStructure src="workers.nbt" />
<DiamondAnnotation pos="1.5 0.5 1" color="#ff00e5ff">
Interface on a furnace
</DiamondAnnotation>
<DiamondAnnotation pos="2.5 0.5 1.8" color="#ff00e5ff">
Interface part on a smoker
</DiamondAnnotation>
<DiamondAnnotation pos="3.5 0.5 1" color="#ff00e5ff">
Crafter
</DiamondAnnotation>
<DiamondAnnotation pos="4.5 1 2.5" color="#ff00e5ff">
Library core and shelf
</DiamondAnnotation>
</GameScene>

- Each shelf takes four recipe memories. Use a shelf with memory to put it in, use it empty-handed to open its slots,
  sneak-use it empty-handed to take the last memory out.
- The book holds as many recipes as the memory adds up to: 32, 128, 512 and 2,048 per tier by default.
- Memory cannot be taken out while the book would then hold more than it can. A broken shelf drops its memory but the
  book keeps every recipe; it takes no new ones until there is room again.
- One library per network: a second core does nothing. Two cores touching the same shelves both stop.
- Breaking the core keeps the book: the core's item brings it back.
- Use the core to see the book's size and memory, and to [share recipes](recipe_data.md) with recipe data.

<RecipeFor id="maxtech_storage:recipe_library_core" />

<RecipeFor id="maxtech_storage:recipe_library_shelf" />

<RecipeFor id="maxtech_storage:recipe_memory_1" />

## Recipe Book

The [Encoding Terminal](encoding_terminal.md)'s book button lists the book. Changes need craft access
([security](security.md)).

- Recipes the workers' machines can run are detected and listed greyed; click one to add it to the book. A greyed line
  says why it cannot run.
- The Encoding Terminal's panel writes new recipes. **+ New** and a click on a recipe open the editor for larger ones:
  crafting table, stonecutter, smithing table or processing (up to 81 inputs and 6 outputs, with amounts and chances).
  With JEI, REI or EMI, + fills the open editor. Pick the worker, then Save.
- A machine nothing detects: [record one craft](recipe_recorder.md). Storage's machines add their recipe with
  **Export to Recipe Book**.
- Several recipes for one item: the highest priority (-999 to 999) goes first, falling back when materials run out; at
  equal priority, book order decides.

## Workers

Workers run the book's recipes: an [interface](interface.md) works the machines it faces, a [Crafter](crafter.md) the
crafting-table, stonecutter and smithing recipes. A label makes a group: a recipe for a labelled group runs only on
workers with that label. A job whose workers are all busy waits for one.

## Generator provider

A <ItemLink id="maxtech_storage:generator_provider" /> faces a machine that makes something from nothing, such as a
cobblestone generator. Set the output in its screen; the network then counts it as craftable. It gives a redstone
signal while a job needs the output and pulls what arrives. Face it at the machine itself, not a shared chest. It also
runs the book's generator recipes for the block it faces, or for its label as the group.

<RecipeFor id="maxtech_storage:generator_provider" />

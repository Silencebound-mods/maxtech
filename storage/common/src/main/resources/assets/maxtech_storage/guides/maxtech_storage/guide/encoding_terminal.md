---
navigation:
  title: Encoding Terminal
  icon: maxtech_storage:encoding_terminal
  parent: terminals.md
  position: 10
item_ids:
  - maxtech_storage:encoding_terminal
  - maxtech_storage:encoding_terminal_part
---

# Encoding Terminal

The <ItemLink id="maxtech_storage:encoding_terminal" /> (block or cable part) writes recipes into the network's
[Recipe Book](recipe_library.md). It has the terminal's item grid, and under it an encoding panel. Saving needs craft
access ([security](security.md)); there are no pattern items.

- Pick the mode with the tabs on the right: crafting, processing, smithing or stonecutting.
- Click a cell with an item on the cursor to put a copy of it there; right-click puts one. Nothing leaves your hand
  or the network. An empty hand clears the cell. Shift-click with a bucket or tank to put its fluid in a processing cell.
- With JEI, REI or EMI, + on a recipe fills the cells, the mode and the machine. Recipes with more than nine inputs or
  three outputs are cut.
- The toggles above the grid clear it and allow item or fluid substitutes.
- **Save** adds the recipe to the book. The gear beside it opens **More**: the machine it runs on, the priority, the
  amount of the selected cell and whether it is enabled. A processing recipe runs on the first machine the network's
  [workers](recipe_library.md#workers) offer unless you pick one.
- The book button in the left toolbar opens the Recipe Book: search, enable, prioritise, edit and share the saved and
  detected recipes.

A broken terminal keeps its cells and settings in its item.

<RecipeFor id="maxtech_storage:encoding_terminal" />

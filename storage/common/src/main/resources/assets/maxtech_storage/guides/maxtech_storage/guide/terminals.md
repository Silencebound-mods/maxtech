---
navigation:
  title: Terminals, chest and portable cell
  icon: maxtech_storage:storage_terminal
  position: 40
item_ids:
  - maxtech_storage:storage_terminal
  - maxtech_storage:crafting_terminal
  - maxtech_storage:crafting_terminal_part
  - maxtech_storage:encoding_terminal
  - maxtech_storage:encoding_terminal_part
  - maxtech_storage:storage_chest
  - maxtech_storage:portable_storage_cell
  - maxtech_storage:view_filter
---

# Terminals, chest and portable cell

All of them open a searchable grid of everything stored.

The <ItemLink id="maxtech_storage:storage_terminal" /> shows what its network holds. Left-click takes a stack, right-click
half; click with a stack to store it. `@mod`, `#tag` and `$tooltip` refine the search. The rail left of the
panel opens **Filter**: the types the grid lists (items, fluids, Mekanism's chemicals and so on, any mix, separately for
each terminal type), **Craftable** to show only what can be crafted, and the view filter slots. Click with a chemical tank on a chemical to fill it, right-click to empty it. Entries marked "C" can be
crafted ([crafting requests](crafting_requests.md)).

The button right of the sort buttons sets the size: small, medium (three more rows), tall (six more) or fit (as many
rows as the window holds). Each kind of terminal keeps its own size.

Under **Screens** the rail lists **Items** and three groups: **Crafting** (jobs, orders, [recipes](recipe_library.md#recipe-book-tab)), **Network** (log,
history) and **Automation** (stock keepers, export). A group opens the tab you used last; its tabs sit along the top of
its screens, and the rail stays on each of them, so one click switches screens. They grey out while the network has no
power or is not connected. A red or amber dot on one says something needs you, such as a stopped or waiting crafting
job; hover it for why. **Searches** lists the searches you saved (**+ Save search** keeps the one in the box; right-click
one to remove it). The button at the bottom folds the rail to icons and back; a folded rail opens the lists as popups.

<GameScene zoom="3" interactive={true}>
<ImportStructure src="terminals.nbt" />
<DiamondAnnotation pos="1.5 0.5 0" color="#ff00e5ff">
Terminal
</DiamondAnnotation>
<DiamondAnnotation pos="2.5 0.5 0" color="#ff00e5ff">
Crafting terminal
</DiamondAnnotation>
</GameScene>

<RecipeFor id="maxtech_storage:storage_terminal" />

## Crafting terminal

The <ItemLink id="maxtech_storage:crafting_terminal" /> (block or cable part) adds a crafting grid under the item grid.

- Take the result to craft one; the grid refills from the network, then your inventory. Shift-click crafts up to 64
  times.
- Leftovers such as empty buckets go to the network.
- The + button in JEI or REI fills the grid from the network. **Request missing** orders a
  [crafting job](crafting_requests.md) for what is missing (craft access).
- The cross returns the grid to the network. The grid keeps its items; breaking the terminal drops them.

<RecipeFor id="maxtech_storage:crafting_terminal" />

## View filters

A <ItemLink id="maxtech_storage:view_filter" /> limits what a terminal shows. Use it in hand to list up to nine items,
fluids or tags, exact or fuzzy, and pick show listed or hide listed. Put up to four in the slots that **Filter** in the rail opens; an
entry shows if any filter shows it. A terminal block or part drops its filters when broken; a storage chest keeps them
in its item, and a wireless terminal or portable cell carries them in the item.

<RecipeFor id="maxtech_storage:view_filter" />

## Chest and portable cell

The <ItemLink id="maxtech_storage:storage_chest" /> has 54 slots and the same screen, with no network.

<RecipeFor id="maxtech_storage:storage_chest" />

The <ItemLink id="maxtech_storage:portable_storage_cell" /> is a cell with a battery
(<Config key="cells.portable.energyCapacity" unit="MU" />): use it to open its contents anywhere. Charge it on a
controller. Built in the [workbench](workbench.md).

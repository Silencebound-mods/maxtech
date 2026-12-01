---
navigation:
  title: Network builder's wand
  icon: maxtech_storage:builders_wand
  position: 58
item_ids:
  - maxtech_storage:builders_wand
---

# Network builder's wand

The <ItemLink id="maxtech_storage:builders_wand" /> builds with blocks taken from your network.

1. Sneak-use it on a <ItemLink id="maxtech_storage:storage_controller" /> to bind it (needs wireless range and access).
2. Sneak-use it on a block to build with that block; sneak-use in the air to change the mode.
3. Line, wall, floor and box: use it on two blocks for the corners. The shape fills the spaces in front of the clicked
   faces.
4. Extend: use it on a surface to add one layer of the same block.
5. Replace: use it on two blocks; everything between them becomes the picked block and the old blocks go into the
   network. Unbreakable blocks, blocks with contents and blocks that don't drop themselves stay.
6. Use it in the air to undo the last action: placed blocks go back into the network and replaced ones come back
   while the network still has them.

One use changes at most <Config key="tools.wand.maxBlocks" unit="blocks" />.

<RecipeFor id="maxtech_storage:builders_wand" />

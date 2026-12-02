---
navigation:
  title: Drives, cells and bytes
  icon: maxtech_storage:small_storage_cell
  position: 30
item_ids:
  - maxtech_storage:storage_drive
  - maxtech_storage:small_storage_cell
  - maxtech_storage:item_controller_chip
  - maxtech_storage:fluid_controller_chip
  - maxtech_storage:chemical_controller_chip
  - maxtech_storage:source_controller_chip
  - maxtech_storage:essentia_controller_chip
  - maxtech_storage:memory_module_1
---

# Drives, cells and bytes

Items and fluids live in cells. A cell mounted in a <ItemLink id="maxtech_storage:storage_drive" /> offers its space to
the network.

<GameScene zoom="3" interactive={true}>
<ImportStructure src="drives.nbt" />
<DiamondAnnotation pos="1.5 0.5 0" color="#ff00e5ff">
A light for each mounted cell
</DiamondAnnotation>
<DiamondAnnotation pos="2.5 1.5 0" color="#ff00e5ff">
Empty drive
</DiamondAnnotation>
</GameScene>

Use the drive with a cell to mount it (eight slots), empty-handed to open it. A higher **priority** fills first.
Unlink it in the priority tab to set an **insert** and an **extract** priority: fill one store first but empty
another first, such as a buffer chest behind a storage bus. At equal priority, inserts of a type already stored go where it is.

<RecipeFor id="maxtech_storage:storage_drive" />

## Bytes

A cell's space is its memory modules: <ItemLink id="maxtech_storage:memory_module_1" /> gives
<Config key="cells.memoryBytes.tier1" unit="bytes" />. Each type costs <Config key="cells.kindBytes" unit="bytes" />
plus 1 byte per <Config key="cells.itemsPerByte" unit="items" />.

<RecipeFor id="maxtech_storage:small_storage_cell" />

<RecipeFor id="maxtech_storage:item_controller_chip" />

<RecipeFor id="maxtech_storage:memory_module_1" />

Larger cells are built in the [cell workbench](workbench.md).

## Chemical cells

With Mekanism, a <ItemLink id="maxtech_storage:chemical_controller_chip" /> (crafted with an osmium ingot) makes a
chemical cell: gases, infusion types, pigments and slurries, 1 byte per
<Config key="cells.chemicalMbPerByte" unit="mB" />. Radioactive chemicals stay in Mekanism's own storage.
Storage blocks take chemicals too, under the same rules; item and fluid cells take none. Without Mekanism the cell
keeps its chemicals until Mekanism is back.

## Source cells

With Ars Nouveau, a <ItemLink id="maxtech_storage:source_controller_chip" /> (crafted with a Source gem) makes a Source
cell, 1 byte per <Config key="cells.sourcePerByte" /> Source. Storage blocks take Source too. Ports and storage buses
reach Source jars and anything else that offers Ars' Source capability, Source-using machines included.

## Essentia cells

With Thaumaturge, an <ItemLink id="maxtech_storage:essentia_controller_chip" /> (crafted with amber) makes an essentia
cell for any aspect, 1 byte per <Config key="cells.essentiaPerByte" /> essentia. Storage blocks take essentia too.
Ports and storage buses reach a jar through its top. They never store into a void jar or a jar holding another aspect.

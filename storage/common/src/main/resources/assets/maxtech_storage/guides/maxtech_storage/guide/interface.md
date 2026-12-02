---
navigation:
  title: Interface
  icon: maxtech_storage:storage_interface
  position: 55
item_ids:
  - maxtech_storage:storage_interface
  - maxtech_storage:storage_interface_part
---

# Interface

A <ItemLink id="maxtech_storage:storage_interface" /> lets hoppers, pipes and machines next to it use the network as an
inventory and tank. The <ItemLink id="maxtech_storage:storage_interface_part" /> does the same for one cable face
([parts](parts.md)).

<GameScene zoom="3" interactive={true}>
<ImportStructure src="interface.nbt" />
<DiamondAnnotation pos="0.5 0.5 0" color="#ff00e5ff">
Hopper: chest into the network
</DiamondAnnotation>
<DiamondAnnotation pos="1.5 0.5 0" color="#ff00e5ff">
Interface
</DiamondAnnotation>
</GameScene>

<RecipeFor id="maxtech_storage:storage_interface" />

Click a stock slot with a stack to keep that amount filled from the network; fluid slots hold up to
<Config key="interface.fluidTankMb" unit="mB" />. A [crafting card](stock_keeping.md) asks for crafts when the network
runs out. Needs [research](research.md).

**Redstone** (mode tab): ignore, active with a signal or active without one. Inactive, it stocks nothing and takes no
inserts or pulls.

**Machines:** an interface also works machines for the network's Recipe Book: it puts a recipe's inputs in and takes
the outputs back. The part works the block it faces; the block works every machine beside it. Interfaces with the same
label form a group that shares a recipe's crafts, idle ones first. A batch lost with its machine (broken, or nothing
came back) is sent to the group again, its inputs taken from storage again; a machine that loses three in a row is
stuck with "machine lost" until another machine takes its place. With no machine left, the job waits.

**Detected recipes:** the Recipe Book lists the recipes of the machines interfaces face (furnaces, campfires, the
brewing stand, Storage's machines; Mekanism and Create machines when installed), greyed until you enable each one. A
stonecutter or smithing table lists its recipes for the Crafter. Fuel is not part of a detected recipe. A greyed line
says why a recipe cannot run; one that a datapack removed stays, marked missing. Packs add machines in
`data/<namespace>/maxtech_storage/worker_recipe_types/`.

**Blocking** (mode tab): off, wait until the machine's inputs are empty, full sets only (never next to a broken set), or
one batch until its result is back.

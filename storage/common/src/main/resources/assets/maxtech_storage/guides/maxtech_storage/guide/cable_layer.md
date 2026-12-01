---
navigation:
  title: Cable layer
  icon: maxtech_lib:conduit_layer
  parent: cables.md
  position: 25
item_ids:
  - maxtech_lib:conduit_layer
---

# Cable layer

The <ItemLink id="maxtech_lib:conduit_layer" /> lays a run of any cable between two points.

1. Sneak-use it on a cable to lay that cable, tier and colour.
2. Use it on a block to set the start, then on a second block to set the end. The run shows as ghosts and the
   piece count appears.
3. Use it on the end again (or in the air) to lay the run.

Use it in the air for its settings:

- **Use**: lay a run, or pick up the connected cables between two cables you click.
- **Path**: shortest, straight lines with corners, or along floors and walls.
- **Route**: on the surface; deep, at a set depth below the lower end, where dug blocks drop as if mined; or covered, in the top
  block of the ground, which stays on the cable as a facade.

Sneak-use it in the air to drop a planned run, or to take back the last run's cables. Dug blocks are not put back
and energy is not refunded.

Cables come from your inventory. Sneak-use the layer on a <ItemLink id="maxtech_storage:storage_controller" /> to
take them from that network instead, and to store what it digs there (needs wireless range and access).

Each cable costs <Config key="tools.layer.energyPerCable" unit="MU" />, each dug or covered block
<Config key="tools.layer.energyPerDug" unit="MU" />. A run is at most
<Config key="maxtech_lib:conduitLayer.maxLength" unit="blocks" />.

<RecipeFor id="maxtech_lib:conduit_layer" />

---
navigation:
  title: Display panels
  icon: maxtech_storage:display_panel
  position: 95
item_ids:
  - maxtech_storage:display_panel
  - maxtech_storage:display_panel_part
  - maxtech_storage:smart_label
---

# Display panels

A <ItemLink id="maxtech_storage:display_panel" /> shows one value of its network as a hologram; the
<ItemLink id="maxtech_storage:display_panel_part" /> sits on a [cable's face](parts.md). A
<ItemLink id="maxtech_storage:smart_label" /> shows one reading of the block it sits on.

<RecipeFor id="maxtech_storage:display_panel" />

Touching panels merge into a wall, up to <Config key="display.maxWallSize" /> by
<Config key="display.maxWallSize" />. Use a panel empty-handed to pick its source: counts, power, bytes, logic notices,
your own text (colour and `{count:...}` markup), task board, build list, production stats or crafting status. Graphs need the
Holographic Displays [research](research.md).

## Styles

The mode button also offers faces for a value: a big number with an arrow for where it is heading, progress toward a
target, a status light (green, amber or red, each with a glyph), a gauge, a ring and a sparkline beside the value. They
draw from what the screen already shows, so they cost the server nothing. Progress, light, gauge and ring compare the
value with a typed target (`2000`, `2,000` or `1.5k`), or with the source's maximum when it is blank; the light button
picks the amber and red percentages and whether a full or an empty value is the bad one.

## History charts

Records one value over 1, 4 or 24 hours, up to <Config key="history.maxSeriesPerNetwork" /> values per network.

## Alarm panel

Lists the controller's [alarms](controller.md#alarms); right-click a new one to acknowledge it.

## Crafting status

Lists the network's unfinished crafting jobs, newest first: item, amount, a progress bar and whether the job waits for a CPU,
runs, waits for ingredients or is stuck (and why). Up to 32 rows.

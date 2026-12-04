---
navigation:
  title: Display panels
  icon: maxtech_storage:display_panel
  position: 95
item_ids:
  - maxtech_storage:display_panel
  - maxtech_storage:display_panel_part
  - maxtech_storage:full_display
  - maxtech_storage:smart_label
  - maxtech_storage:display_copier
---

# Display panels

A <ItemLink id="maxtech_storage:display_panel" /> shows one value of its network as a hologram; the
<ItemLink id="maxtech_storage:display_panel_part" /> sits on a [cable's face](parts.md). A
<ItemLink id="maxtech_storage:smart_label" /> shows one reading of the block it sits on. A
[hologram projector](holograms.md) shows the same as a floating panel.

<RecipeFor id="maxtech_storage:display_panel" />

Touching panels merge into a wall, up to <Config key="display.maxWallSize" /> by
<Config key="display.maxWallSize" />. Use a new panel empty-handed and it opens on ten presets: item counter, storage
usage, power, text sign, task board, alarms, production, crafting status, top items and stock target. One click sets
the source, style and window, and the settings follow with a preview of the face. The settings show only what the
source uses; the source button opens the sources by group (counts, rates, power, storage, text and lists), and the
presets button goes back to the grid. Graphs need the Holographic Displays [research](research.md). A new panel placed against a chest, tank, energy store or
machine starts with that block, no setup: a chest shows its items as an icon grid, a machine what it does
(running, idle, no energy), a tank or energy store its fill or charge ("Block behind").

An item counter counts the item you put in its slot. Right-click the slot with a filled bucket or another filled
container (a chemical tank) to count what it holds instead, in its own unit. A smart label used with a filled chemical
tank counts the chemical; used with a filled bucket it counts the bucket item, not the fluid.

A panel links to a [cable](cables.md) only through its back, where the plate sits against the block behind it, so run
the cable behind the screen.

## Copying settings

The <ItemLink id="maxtech_storage:display_copier" /> copies a display's settings: sneak-use on a display copies them,
use on another display pastes them on its whole wall. Displays you have no full access to keep their settings.

Sneak-use in the air starts the pick mode: use on a display, then on a drive, an energy cell, a chest, a tank or a
machine, and the display shows it. A chest, tank or machine can be up to <Config key="display.pickRange" /> blocks away.

<RecipeFor id="maxtech_storage:display_copier" />

## Full-block display

A <ItemLink id="maxtech_storage:full_display" /> is a whole block with the screen on one face and the same settings,
sources and styles as a panel. It joins walls only with other full-block displays and links to cables on its five sides
without the screen. Craft it from a panel and a small cell casing; the settings come along. One shapeless craft turns it back into the
panel with its settings and returns the casing.

<RecipeFor id="maxtech_storage:full_display" />

## Styles

The mode button also offers faces for a value: a big number with an arrow for where it is heading, progress toward a
target, a status light (green, amber or red, each with a glyph), a gauge, a ring and a sparkline beside the value. They
draw from what the screen already shows, so they cost the server nothing. Progress, light, gauge and ring compare the
value with a typed target (`2000`, `2,000` or `1.5k`), or with the source's maximum when it is blank; the light button
picks the amber and red percentages and whether a full or an empty value is the bad one.

More faces suit one source each. **Top items** lists the items stored most, as an icon grid or a table with a count
and a rate per minute (what came in minus what went out; it counts only while someone looks). **Storage by type** with
the stacked bar splits the used bytes into items, fluids and other. **Time left** says "Full in 3 h" or "Empty in
20 min" from how the value moved over the window, against the target or maximum. **Hourly bars** turns a history chart
into one bar per hour, and the **ticker** scrolls the text, the newest notices or the value on one line.

## Custom displays

**Edit as text** on the preset grid opens the face as a template, filled with what the settings show. Each line is a
line of the face; saving makes the display custom, and **Back to preset** (click twice) shows the preset again. Up to
<Config key="display.templateLines" /> lines and <Config key="display.templatePlaceholders" /> placeholders; the line
under the editor names the first mistake by line and column. Item ids without a namespace mean `minecraft:`.

| Placeholder | Shows |
| --- | --- |
| `{count iron_ingot}`, `{count #c:ingots/iron}` | stored amount of an item or a tag; an id no item has names another resource (`{count mekanism:hydrogen}`) |
| `{rate iron_ingot 5m}` | change of that amount per minute over `10s` to `1h` (default `1m`) |
| `{top 1}` | the most stored item and its count (up to `{top 16}`) |
| `{bytes used}`, `{bytes free}`, `{bytes percent}` | cell bytes |
| `{power stored}`, `{power in}`, `{power out}` | stored MU, MU per tick in and out |
| `{eta full}`, `{eta empty}` | time until the cells are full or empty |
| `{jobs running}`, `{job iron_ingot progress}`, `{alarms count}` | crafting jobs, a job's percent, active alarms |

| Widget | Draws |
| --- | --- |
| `{bar {count iron_ingot} 10k}` | a bar filled to value over max |
| `{light {alarms count} 1 3}` | a light: green, amber from the second number, red from the third; lower is worse when the third is smaller |
| `{icon diamond}` | the item's icon; a chemical's id (`{icon mekanism:hydrogen}`) draws the chemical |

A widget's numbers are amounts (`500`, `1.5k`) or a placeholder in braces. Each widget counts toward the placeholder
limit, as does each placeholder inside it.

Tags: `{cyan}`, `{amber}`, `{green}`, `{red}`, `{gold}`, `{dim}`, `{bright}` and `{bold}`, each closed by `{/}`;
`{right}` puts the rest of the line against the right edge. Write `\{` for a brace. Typing inside braces suggests
names, items and tags; Tab or Enter takes one. Values are read only while someone sees the display.

### Layout script

**Layout script** in the editor turns the text into a script that places widgets: one widget per line, the first line
is `#script`. Same placeholders, limits, error line and preview; **Back to preset** works as before.

```
#script
row: icon diamond | big {count diamond}
row: sparkline {rate diamond 5m}
columns 2
  gauge {power stored}
  ring {bytes percent}
```

`row:` puts widgets side by side, separated by `|`. `columns N` (1 to 4) takes the indented lines below it, one widget
each, and fills the columns left to right. A line that is not indented ends the block.

| Widget | Shows |
| --- | --- |
| `text <line>`, `ticker <line>` | a template line; the ticker scrolls when it is too long |
| `big v`, `eta v` | the value large; time left |
| `progress v max`, `bar v max` | a bar with the amount and percent; a plain bar |
| `light v warn bad` | a status light |
| `gauge v [max]`, `ring v [max]` | a dial and a ring; the maximum is 100 without one |
| `sparkline v` | the value and its recent course |
| `histogram v ...`, `stacked v ...` | bars side by side; one bar split by the values |
| `icon item` | an item's icon |
| `grid x ...`, `table x ...` | items with counts; each is an item id or a placeholder such as `{top 1}` |

## History charts

Records one value over 1, 4 or 24 hours, up to <Config key="history.maxSeriesPerNetwork" /> values per network.

## Alarm panel

Lists the controller's [alarms](controller.md#alarms); right-click a new one to acknowledge it.

## Crafting status

Lists the network's unfinished crafting jobs, newest first: item, amount, a progress bar and whether the job waits for a CPU,
runs, waits for ingredients or is stuck (and why). Up to 32 rows.

## Crafting blockers and steps

Two more list sources follow one crafting job. Put an item in the slot to follow the newest job making it; without one the
screen follows the newest running job and moves on when it ends.

- **Crafting blockers** lists only what holds the job up: no free CPU, no power, a machine's stuck reason, or an ingredient
  the network lacks ("Iron gear: waiting for 12 Iron ingot").
- **Crafting steps** lists one row per crafting step in the order they run: crafts done of total, a bar, and done, running or
  waiting with the reason.

A layout script can place either as a widget: `blockers` or `steps`, optionally followed by an item
(`steps iron_gear`). A script takes one of the two. Not yet seen in a running client.

## Crafting CPUs

Shows the network's crafting CPUs (also those of a linked subnet). The style button switches between two views. *One line per
CPU* gives each CPU a row: the item it makes, a bar, crafts done of total and the time left at the pace so far; an idle CPU
reads "idle". *Running steps* lists the steps with crafts in machines now across all CPUs, most first (the top eight); a
Recipe Book step shows its workers ("2 of 5 busy"), in amber with the reason while only stuck ones are left. Not yet seen
in a running client.

---
navigation:
  title: Hologram projectors
  icon: maxtech_storage:hologram_projector
  parent: displays.md
  position: 1
item_ids:
  - maxtech_storage:hologram_projector
  - maxtech_storage:advanced_hologram_projector
---

# Hologram projectors

A <ItemLink id="maxtech_storage:hologram_projector" /> projects a floating, see-through panel above itself that shows
anything a [display panel](displays.md) shows. The panel faces the way the projector's front faces. A basic projector
projects panels up to 3 by 3 blocks, an <ItemLink id="maxtech_storage:advanced_hologram_projector" /> up to 8 by 8.

<RecipeFor id="maxtech_storage:hologram_projector" />

Projectors need the Holographic Displays [research](research.md) and a network: each one draws
<Config key="holograms.energyPerProjector" /> MU per second plus <Config key="holograms.energyPerPanelBlock" /> MU per
second for each block of its panel. When the network cannot pay, the panel goes dark.

## Setup

Use a projector to set the panel's size, offset, distance, rotation and tilt (sneak-click for larger steps), its
colour, scanlines and whether it turns to face the player. **Content...** opens the display settings for what it shows.
There are no handles in the world.

**Style** picks how the content shows: a flat panel, a spinning render of the item it shows (the counted item or the
top item) with its value below, a 3D bar chart of its top items, or of its value over the last minutes, rising from
the projector, or a **Button**: a panel whose click starts logic rules instead of opening anything.

**Pages** keeps up to 8 content setups: **+** adds a copy of the shown page, **x** removes it, the arrows switch between
them. **Content...** sets up the shown page.

## Logic rules

[Logic](logic_controller.md) rules change what a panel shows, never its size or place: **Show/Hide hologram**, **Set page**,
**Set tone** (own colour, teal, amber or red), **Set text/value** (`{value}` in the text shows the value), **Set
highlighted item** (the spinning item) and **Set chart values** (a list or number inputs, up to 16 columns). They name
projectors by label, on the controller's own network only. A panel takes at most
<Config key="holograms.logicUpdatesPerSecond" /> changes a second; a faster rule shows its newest change.

Two events start rules: **Hologram clicked** fires when a player clicks the button panel with that label (a node
without a label matches only a button without one). A press starts rules that act with the owner's authority, so it
needs the access set under **Press needs** in the projector's screen (craft by default), not just viewing. And **Player near projector** fires when the first player comes within the projector's **Player near** range (2
to 16 blocks, set in its screen) and when the last one leaves.

## Clicking a panel

A lit panel under the cursor glows brighter. Use it to open what it shows: a terminal for item counts, top items and
storage use (searching for the item shown), a CPU's view for crafting panels. On a task board, alarm panel or material
list a click works on the row as on a display wall. Each needs access to the network; nothing is typed on a panel.

## Merging

Projectors placed side by side or stacked, facing the same way, merge into one screen: its width is what the bottom row
projects together, its height what the left column projects. Set one to **Stands alone** to keep it out.

A panel a rule hides takes no clicks, but it still draws its energy.

Panels are hidden behind walls, give no light and are not drawn beyond the view distance in Lib's client config.

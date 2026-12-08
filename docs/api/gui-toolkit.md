# Building a screen with the GUI toolkit

How a mod gives a block a screen in the MaxTech look against Lib's api jar alone (ADR-0016): slots, tanks, an energy
bar, progress, a status line, all declared once. Lib builds the server menu, the client menu, the value sync and the
screen; the mod writes no menu class, no screen class and no client code. Everything named here is in
`lib.api.menu`, `lib.api.inventory`, `lib.api.style` or `lib.neoforge.api.inventory`, and is experimental until Farms
ships (`docs/api/lib-1.0.md`). Lib's dev-only demo machine, `ToolkitDemo` in `lib/neoforge/src/gametest`, uses every part
below, and the `toolkit_api_*` GameTests open it through the api only. In a dev client run `/maxtech_lib_demo toolkit`
(gamemaster) to place one in front of you.

## The parts

- **The host** is the server-side object the menu shows, usually the block entity. It owns the state: an `ItemSlots`,
  `FluidTank`s, an `EnergyEndpoint`, and the plain numbers the menu reads.
- **A `MenuDefinition<H>`** is made once with `Menus.define(modId, name, hostClass, body)`, usually in a static field. The
  body declares the parts on a builder and sets a layout; each declaration returns a handle the layout uses.
- **Values** are read from the host by getters (`m.progress(current, total)`, `m.energy(getter)`, `m.intValue(getter)`,
  `m.enumValue(type, getter)`, `m.tank(getter)`). Lib reads them on the server every tick the menu is open and sends
  only what changed, in one payload; the screen reads them from a `MenuValueView`. Getters run on the server thread.
- **Inventories** are `ItemSlots` built from an `ItemSlots.Builder` that gives each slot a role (`input`, `output`,
  `display`), a filter and a limit. `m.items(getter, shape)` takes the host's inventory and the same shape (the client
  menu builds an empty copy from it); `m.slots(items, from, to)` makes a group of slots to place in the layout.
  An `input` slot takes what its filter accepts; an `output` slot only gives (players take, never put); the same roles
  apply to hoppers and pipes through `Handlers.items(slots)`.
- **Tanks**: `m.tank(host -> host.tank)` for a `FluidTank`: a click with a bucket or other fluid container on the gauge
  fills the container from the tank or empties it into the tank, and the server does it. `m.tank(kind, getter)` shows a
  `ResourceTank` of any other type without clicks. Contents that no longer load show as "Unknown" with their amount.
- **Shift-click**: `m.shiftClick(groups...)` names the groups shift-clicked stacks go to, in order, each filled before
  the next. Groups not named never receive shift-clicks; a stack no group takes moves between inventory and hotbar.
- **Theme**: `m.theme(new AccentTheme(accent, accentDim, barTop, barBottom, text, heading))` (default
  `AccentTheme.LIB`, the Storage cyan). Title: `m.title(langKey)` (default `container.<modId>.<name>`).
- **Settings the player changes**: `m.cycle(enumValue, (host, choice) -> host.setMode(choice))` declares a server
  action over a synced enum whose constants implement `MenuChoice` (a lang key for the name; the hint key is the name's
  key plus `.hint`). `Layout.cycleButton(action, key, width)` shows it: the current choice as the label, a left click
  asks the server for the next one and a right click for the previous one, and the tooltip is `key` (with the choice
  as `%s`) over the choice's hint. The server takes only constants of the enum, only while the menu is open, and calls
  the setter on the server thread; the setter saves the host and wakes what the value controls.
- **Side config**: `PortValue port = m.port(host -> host.port, ResourceTypes.ITEM, ResourceTypes.FLUID)` syncs the
  host's `TransferPort` for those types (face modes, allowed modes), its facing (the block's `HORIZONTAL_FACING` or
  `FACING`, or `m.port(getter, host -> facing, kinds...)`) and its block state. `m.sideConfig(port)` adds the standard
  side tab; `Layout.faces(port, kinds...)` puts the same node in the panel instead. See "Side config" below.
- **Open and close rules**: by default a block entity host keeps the menu open while the block stands and the player is
  in reach; `m.validWhile((host, player) -> ...)` replaces that.

## Layout

`Layout` nodes are plain data: `row`, `column` (with a gap or the default), `slots(group, columns, rows)`,
`tank(value, width, height)`, `energy(value, height)`, `progress(value, ARROW | FLAME)`, `label(key, width)`,
`value(intValue, key, width)` (the lang text gets the number as `%s`; experimental
`value(intValue, key, width, shownWhenNonZero)`, see below), `status(enumValue, width)` (the enum implements
`MenuStatus`: a lang key and a tone, which colours the dot), `cycleButton(action, key, width)` (16 tall),
`faces(port, kinds...)` (experimental, see below), `spacer` and `playerInventory()`. Lib places everything, slots included, from the layout; text is fitted into its box and never
moves anything.

**Hiding a value line.** `Layout.value(value, key, width, shownWhenNonZero)` (experimental) shows the line only while
another `IntValue` of the same definition (or the line's own) is not 0, e.g. a hub's "Sampler: N%" while a sampler is in.
The condition is synced like any value. The box keeps its size and place while hidden, so nothing else moves and the
server and clients still agree on the geometry; the screen draws and narrates nothing for a hidden line.
`Layout.Value#shownIn(MenuValueView)` answers it; Lib's screen asks it, a custom screen that draws a definition's
value lines itself must call `shownIn` before drawing or narrating one, and tests ask it too (`MenuTesting` sessions give
the client's view).

Rules the definition checks (`MenuDefinition.problems()`):

- the panel and its title tab must fit 320 by 240 pixels, no two boxes may overlap;
- every slot group is placed once, in enough cells, and no two groups share a slot;
- the player's inventory is placed at most once; status lines show an enum that implements `MenuStatus`;
- every handle comes from this definition.

**Problems throw in dev runs** (`IllegalStateException`, at the definition or at `register` for one built before Lib's
construction); in a built game the definition keeps working and the problem is logged. So a layout that passes in dev
passes on every client.

**Layouts and inventory shapes must not depend on config, the side or any other state that can differ between a server
and its clients.** The server and each client build the menu from the same definition and must place the same slots at
the same positions; build both from constants only. Values may of course come from config, since they are only read on
the server.

## Registering and opening

Declare the `maxtech_lib` dependency with `ordering = "AFTER"` in `neoforge.mods.toml`, then register during mod
construction (the same moment as other `Registrars`):

```java
public final class LabBlockEntity extends BlockEntity {
    static final ItemSlots.Builder SLOTS = ItemSlots.builder(11)
            .input(0, 1, stack -> stack.is(Items.RAW_IRON))   // filtered input
            .input(1, 2, stack -> stack.is(Items.COAL))       // fuel
            .output(2, 11);                                   // 3x3 output, take only

    final ItemSlots slots = SLOTS.build(slot -> setChanged());
    final FluidTank tank = FluidTank.create(4000, this::setChanged);
    final EnergyEndpoint energy = EnergyEndpoint.buffer(10_000, 0, 0, EnergyPriority.LEFTOVERS);
    int progress;

    static final MenuDefinition<LabBlockEntity> MENU = Menus.define(MOD_ID, "lab", LabBlockEntity.class, m -> {
        MenuItems<LabBlockEntity> items = m.items(host -> host.slots, SLOTS);
        MenuSlots input = m.slots(items, 0, 1);
        MenuSlots fuel = m.slots(items, 1, 2);
        MenuSlots output = m.slots(items, 2, 11);
        TankValue tank = m.tank(host -> host.tank);
        EnergyValue energy = m.energy(host -> host.energy);
        ProgressValue arrow = m.progress(host -> host.progress, host -> 100);
        m.theme(MINT);
        m.shiftClick(input, fuel);
        m.layout(Layout.column(
                Layout.row(Layout.tank(tank, 18, 54),
                        Layout.column(Layout.SMALL_GAP, Layout.slots(input, 1, 1), Layout.slots(fuel, 1, 1)),
                        Layout.progress(arrow, Layout.ProgressShape.ARROW), Layout.slots(output, 3, 3),
                        Layout.energy(energy, 54)),
                Layout.playerInventory()));
    });
}
// during mod construction:
LabBlockEntity.MENU.register(Registrars.create(MOD_ID, Registries.MENU));
// in the block's useWithoutItem, on the server:
LabBlockEntity.MENU.open(serverPlayer, blockEntity);
```

Expose the same inventories to the world with `Handlers.items(slots)` and `Handlers.fluids(tank)` in a
`RegisterCapabilitiesEvent`. Save them with `slots.save(out.child("slots"))` and `slots.load(...)`; drop them with
`slots.dropContents(level, pos)` in `preRemoveSideEffects`.

Lang: the title key, label and value keys, and each status constant's key are yours. Update values from a task in
Lib's scheduler group of the level (`TaskSchedulers.newGroup`), never from a ticker; the screen follows by itself.

## Redstone control

`RedstoneControl` (`lib.api.machine`, experimental) holds a machine's `RedstoneMode`: `IGNORE` (default),
`WITH_SIGNAL`, `WITHOUT_SIGNAL` or `PULSE` (one run per rising edge; Lib 0.59.0 renamed Always, High and Low and dropped
Never, and old saves load under the new names). Compose it into the block entity; nothing ticks:

```java
final RedstoneControl redstone = new RedstoneControl(this::setChanged, task::wake, true); // true: offers Pulse
// block:        neighborChanged(...) -> machine.redstone.neighbourChanged(level, pos)
// block entity: onLoad -> redstone.start(level, worldPosition); save/load -> redstone.save(out.child("redstone"))
// process:      if (redstone.tryStartRun()) { startRun(); }   ...   on finish or reset: redstone.runEnded();
// menu:         m.redstoneTab(1, h -> h.redstone, true);   // mode row, plus the Drop/Queue row for Pulse
```

Only a machine with a single run offers Pulse: build its control with `pulses` true, gate every run start on
`tryStartRun()` (in pulse mode it uses one counted edge) and call `runEnded()` when the run finishes or is dropped;
`MachineProcess` does both. A control without pulses refuses the mode and loads it as Ignore. `PulseOverflow` decides
what an edge does while a run goes on or another edge waits: `DROP` (default) ignores it, `QUEUE` keeps it, up to
`RedstoneControl.MAX_QUEUED` (64). A changed mode drops waiting edges. The mode, overflow, last reading, waiting edges
and running flag are saved, so a reload neither loses nor doubles an edge. Lib ships the English names
and hints of the modes. The demo machine (`/maxtech_lib_demo toolkit`) has the button; its arrow runs by the mode.

## Side tabs

A definition declares tabs for the column on the panel's right edge (experimental, Lib 0.58.0). Each takes an
`order` (lower first, ties in declaration order); the screen shows only the tabs present now, with no gaps.

```java
CycleAction<OnOff> sounds = m.toggle(h -> h.sounds, (h, on) -> h.setSounds(on));      // an On/Off cycle action
CycleAction<HoloMode> mode = m.cycle(m.enumValue(HoloMode.class, h -> h.mode), (h, next) -> h.setMode(next));
m.tab(0, TabIcon.sprite(id("icon"), 12, 12), "gui.mymod.tab.machine", rows -> rows
        .header("gui.mymod.machine")
        .row("gui.mymod.sounds", sounds)
        .row("gui.mymod.mode", mode, values -> values.get(sounds.value()).on())          // greyed while sounds are off
        .changedWhen(values -> !values.get(sounds.value()).on()));                       // accent dot on the tab
m.redstoneTab(1, h -> h.redstone);                  // Ignore / With signal / Without signal; (.., true) adds Pulse
MenuSlots cards = m.upgradesTab(2, items, 11, 13);  // card slots in the flyout; name them in shiftClick, slotNotes greys
m.sidesTab(3, port);                                // the side config below
m.guideTab(4, guideId, pageId);                     // opens a GuideME page; hidden while the page does not exist
LabelValue label = m.labelTab(5, h -> h.label, (h, next) -> h.setLabel(next));
```

A row (layout C) is a label with a compact cycle button: a left click asks the server for the next choice, a right
click for the previous one, and the definition's setter validates it like any cycle action. `cycle(value, choices,
setter)` limits a button to some constants; the server refuses the others. The row's tooltip is "label: choice", then
the lang key `<label>.hint` and the choice's hint when the language has them. A tab of headers alone does not show.

The label tab edits a `MachineLabel` (text and dye colour, cleaned like Storage's device labels). The server cleans
every edit again; the setter should keep and save it. Keep it on the block's item with
`label.writeTo(components)` in `collectImplicitComponents` and `MachineLabel.readFrom(ComponentInputs.holder(input::get))`
in `applyImplicitComponents` (Lib's `maxtech_lib:machine_label` component). The demo machine shows every kind of tab.

## Side config

A machine with a `TransferPort` (ADR-0018) lets the player set each face per type to off, push or pull:

```java
PortValue port = m.port(host -> host.port, ResourceTypes.ITEM, ResourceTypes.FLUID);
m.sideConfig(port);                        // one side tab; or Layout.faces(port) inside the layout
```

The node (`Layout.FACES_WIDTH` wide) has a block preview on top, then (with several types) a row of type buttons
(`Layout.FACES_SWITCHER` high) and one block net of 18 pixel faces for the chosen type, three faces wide: top above front,
then left, front and right, bottom below front and back in the bottom right corner (owner 2026-12-08). The net and the preview
show the chosen type (the first at the start, kept while the screen is open). Each face button shows the block next to the host
on that side, small, and names it in the tooltip; a multiblock shows the neighbours of the block entity the menu was opened on.
Faces are named relative to the host's facing as a player in front of the block sees them, with top towards north for a block
facing up or down (`RelativeFace`, owner 2026-11-28). The facing is the block's vanilla `HORIZONTAL_FACING` or `FACING` property
(other properties need the getter overload); a host without one gets absolute names. Pushing faces have an orange frame, pulling
faces a blue one, off faces none; a type that allows only off is greyed. A left click asks for the next mode the type allows, a
right click for the previous one; Shift resets the face to off, Ctrl steps the face and gives all six faces that mode (one
button id, face number 6, `MenuDefinition.Port.ALL_FACES`; `DefinedMenu.allFacesButton`). The preview turns with a left drag,
and a click on one of its faces works like that face's button.

The server sets the asked-for mode with `TransferPort.setSettings` only when `port.allowed(kind)` holds it, so the
port's settings listener runs as for a wrench; every other click, and any click on a type no faces node shows, is
ignored. With a side config the screen centres the panel, the tab column and the flyout together, so they fit side by
side: the flyout is one net high however many types there are (the type buttons share its width, a long name is shortened).
Name a compat type with the lang key
`kind.<namespace>.<path>` (Lib ships items, fluids and energy); without one the screen shows the id's path.

## Item filters

A host that lets players say which items it takes keeps a `SlotFilter<ItemKey>` (`lib.api.filter`) in a field and
saves it with the filter's codec; the menu edits it:

```java
// block entity:  SlotFilter<ItemKey> filter = SlotFilter.items(9, 3);   // 9 ghost slots, 3 tag slots
//                out.store("filter", CODEC, filter);  with CODEC = SlotFilter.codec(ResourceTypes.ITEM, 9, 3)
// menu:          FilterValue filter = m.filter(9, 3, host -> host.filter, (host, edited) -> host.setFilter(edited));
// layout:        Layout.filter(filter, 9)            // 9 cells a row; the toggles below
// matching:      host.filter.test(ItemKey.of(stack))  // the test allocates nothing
```

The node shows the ghost slots, the tag slots below them and two toggles: allow or deny, and match components (off by
default, so a ghost slot matches every variant of its item). A new filter is an empty deny list and passes everything;
an empty allow list passes nothing. A click on a ghost slot with an item names it (with its components only while the filter matches them, up to `FilterValue.MAX_COMPONENT_BYTES`, 2 KB; a larger item is refused); a right click
or an empty hand clears it. A click on a tag slot with an item names the item's next tag in id order (a right click
the previous one), an empty hand clears it; the slot shows the tag's items in turn. Nothing ever leaves the cursor.
With JEI installed, an item dragged from it onto a ghost slot names itself there.

Every click is a request the server checks: slots past the declared shape, a set with an empty hand and tag positions
past the carried item's tags (read from the server's own cursor) do nothing, and only then does the setter get the
edited filter. The setter should keep it, `setChanged()` and wake what the filter controls. A saved item whose mod is
gone stays in its slot (shown as `?`) and is saved back. The demo machine (`/maxtech_lib_demo toolkit`) has a filter.

## Testing menus

`MenuTesting` (`lib.api.menu`, experimental, for GameTests only) opens a definition for a mock server player, which has
no connection, and captures the values payloads that would go to it:

```java
ServerPlayer player = helper.makeMockServerPlayerInLevel();
try (var session = MenuTesting.open(LabBlockEntity.MENU, player, lab)) {
    lab.progress = 40;
    session.tick();                                   // one server tick of the menu
    session.clientValues().current(arrow);            // what a screen would read: the payloads applied to a client menu
    session.serverValues().amount(tank);              // or what the server read last
    session.pressTankButton(tank);                    // a bucket click on the gauge; true if fluid moved
    session.pressCycleButton(mode, RedstoneMode.WITH_SIGNAL); // a cycle button asking for it; tick() before reading
    session.pressFace(port, ResourceTypes.ITEM, Direction.UP, PortFaceMode.PUSH); // false if the type disallows it
    session.clickFilterSlot(filter, 0, false);        // a ghost slot click with menu().getCarried(); clickFilterTag too
    session.pressFilterMode(filter, true);            // the allow/deny toggle; pressFilterComponents(filter, on)
    session.dropOnFilter(filter, 1, ItemKey.of(Items.APPLE)); // a JEI drop, as its payload reaches the server
    session.shiftClick(input, 0);                     // slot 0 of a group; shiftClickPlayerSlot(i) for the player's
    session.menu().setCarried(new ItemStack(Items.BUCKET));   // vanilla's menu for everything else
}
```

Close the session when the test ends; remove the player yourself. `tick()` counts its own ticks, so two calls in one
game tick send two payloads, also in a frozen level. Never use it in a running game.

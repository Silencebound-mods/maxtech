# MaxTech Lib changelog

Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow semver (PRD §5.8).
Entries before 2026-10-06 are not recorded; 0.2.0 is the first version in this repository's history.
Api changes are marked **Api**.

## [Unreleased]

### Fixed
- Docs: `LabelFlyout` and `MenuDefinition.Builder.labelTab` say that the last label edit is lost when the server closes the menu first.
- Hologram panels no longer hide the translucent blocks behind them (a vat's glass): nothing a panel draws writes depth any more, walls still hide panels.
- Signs, glass, water and particles behind a hologram panel no longer draw over the panel: panels are drawn after the level, farthest first, tested against the depth of the solid level only. Solid blocks and entities in front still hide a panel; glass and water in front no longer tint it.

### Changed
- **Api** Holograms (experimental, Lib 0.62.0, breaking): during level rendering `Holograms.draw`, `drawItem` and `drawChart` queue the panel and Lib draws it after the block entities, so a painter runs after the draw call returns. `HologramPainter<T>` takes the content to draw as its first argument, handed to `draw(..., painter, content)` and `drawItem(..., label, content)`, instead of renderers keeping it in a field around the call.
- **Api** Side tabs (experimental, Lib 0.61.0): a flyout opens right of the tab column and never under an icon; when the window has no room on the right it opens left of the panel, and when it has none there either the column and the flyout move left together over the panel's edge (`SideTabs.place`, `Placement`, `columnRect()`; `SideTabs.flyout` returns the same box). The open tab is joined to its flyout by a line. The tab column and open flyout are exclusion areas for JEI, EMI and REI on every MaxTech container screen (`LibJeiPlugin`, `LibEmiPlugin`, `LibReiPlugin`; Storage's JEI and REI plugins no longer add them). The theme and motion settings left the floating button at a screen's top right: every `TabColumn` ends with a "Screen settings" tab (`ScreenSettings`, theme and motion rows that step on a click), and a MaxTech screen that is no `TabbedScreen` gets a column holding only that tab. `GuiSettings` and its popover are gone.
- **Api** `RedstoneControl.restore(mode, overflow, powered)` (Lib 0.60.0) sets the values without saving or waking, for hosts that migrate old data.
- **Api** Redstone modes (experimental, Lib 0.59.0, breaking): `RedstoneMode` is `IGNORE`, `WITH_SIGNAL`, `WITHOUT_SIGNAL` and `PULSE`, shown as "Ignore", "With signal", "Without signal" and "Pulse"; `ALWAYS`, `HIGH` and `LOW` are renamed and `NEVER` is gone. Saves load the old names as the new modes (and `never` as Ignore). Pulse is offered only by a control built with `new RedstoneControl(changed, wake, true)`: the host gates each run on `tryStartRun()` (uses one counted edge in pulse mode) and calls `runEnded()` after it; `MachineProcess` does this. `consumePulse()` and `MAX_PENDING` are gone. The new `PulseOverflow` (`DROP`, default, or `QUEUE`, up to `RedstoneControl.MAX_QUEUED` = 64) decides what an edge during a run does; `MenuDefinition.Builder.redstone(control, pulse)`, `pulseOverflow(control)` and `redstoneTab(order, control, pulse)` offer Pulse and add an "Extra pulses" row that works only in pulse mode.
- **Api** Menu tab rows (experimental): the server refuses a click on a row's action while the row is disabled or its tab hidden, unless a layout button or another usable row holds the action.
- **Api** The label flyout hands an edit to its binding once (Enter, a colour, the second button, closing the flyout or the screen) instead of on every keystroke; `TabbedScreen.onClose` closes the open flyout first. Storage's device label tab sends fewer label payloads as a result.
- **Api** Menu definitions declare side tabs (experimental, Lib 0.58.0): `MenuDefinition.Builder.tab` takes a tab of section headers and one-line rows (label left, compact cycle button right, machine settings layout C) bound to cycle actions; `toggle` makes an On/Off action (`OnOff`), `cycle(value, choices, setter)` limits a button to some constants and the server refuses the rest. Ready-made tabs: `redstoneTab` (Always, High, Low over a `RedstoneControl`), `upgradesTab` (card slots in the flyout; `slotNotes` greys locked cards), `sidesTab` (the side config at an order; `sideConfig` is `sidesTab(0, ...)`), `guideTab` (opens a GuideME page, hidden without it) and `labelTab` (Lib's label flyout over a new `MachineLabel`, kept on the block's item in the `maxtech_lib:machine_label` component). `MenuDefinition.tabs()`, `MenuTab`, `TabIcon`, `LabelValue`, `MenuValueView.label`, `MenuTesting.Session.editLabel`, `CycleAction.constants()`/`offers()`, `TabColumn.action`, `SideTabs.Tab.action` and the `FlyoutSlot` marker are new. The toolkit screen is a `TabbedScreen` now, and the upgrades flyout draws its slot frames.
- **Api** Side config (experimental, Lib 0.57.0): one 3-wide net for the chosen kind with a row of kind buttons above it (none with a single kind), instead of a net per kind; the preview always shows the chosen kind. Shift + click on a face resets it to off, Ctrl + click steps it and gives all six faces that mode (one server action, face number 6 of `MenuDefinition.Port.apply`, `DefinedMenu.allFacesButton`); the face tooltip lists both. `Layout.Faces.netY(int)` is `netY()` and `switcherY()`, `Layout.FACES_SWITCHER` is new; the node is shorter with several kinds.
- **Api** Side tabs are api (Lib 0.56.0, experimental), in `lib.api.client.gui.tab`: `SideTabs` (moved from the internal `lib.client.gui.accent`), `TabColumn` (declared tabs in a fixed order, only the present ones without gaps, changed dots and badges), `TabbedScreen`, `SettingsFlyout` (captioned settings, and one-line rows with section headers), `LabelFlyout` and `UpgradesFlyout`; the menu side's `SideTabLayout` and `UpgradeSlot` are in `lib.api.menu`. A mod declares a tab with `tabs().tab(order, icon, title, flyout)`. Storage's device tabs moved from Storage onto them and look and work as before.
- **Api** Side config (experimental, Lib 0.55.0): the block net is 3 wide (top above front, left, front and right, bottom below front, back in the bottom right corner) and each face button shows the block next to that side, framed in the face's mode colour, its name in the tooltip. `PortValue.pos` gives the host's position for this; `Layout.FACES_NET_WIDTH` is new.
- **Api** Holograms (experimental, Lib 0.55.0): a client master switch, `holograms.shown` (on by default), hides every panel; `Holograms.shown()` reads it.
- **Api** Holograms (experimental, Lib 0.54.0): a panel fades in and out over a few ticks instead of flickering; `Holograms.FLICKER_TICKS` is now `FADE_IN_TICKS` (4) and `FADE_TICKS` is `FADE_OUT_TICKS` (4).
- Guide pages may use `<GuideTasks />` (internal): it lists the tasks the page's mod handed Lib for the player, ticked when done.
- The logic canvas makes and opens sub-rules (internal): the new tool at the bottom left makes the selected nodes one sub-rule node whose ports are the wires that crossed the selection; double-click it to edit inside, with a breadcrumb back out (click the last part to rename). The palette lists the network's sub-rules and, inside one, its input and output nodes. Live values, the why line and pins show only on the rule's own level.
- Logic sub-rules (internal, engine and saves): part of a rule can be a sub-rule, run by one node whose ports are its "Sub-rule input" and "Sub-rule output" nodes. A rule saves a copy of each sub-rule it uses (a rule without sub-rules saves exactly as before); the compiler inlines them, so a rule runs and costs as if the nodes were in it, refuses sub-rules that run each other, nests at most 4 deep and counts inlined nodes against the node limit.
- The logic canvas gets groups and arranging (internal): a titled, coloured frame around selected nodes that moves them together, folds to its title bar, and is saved with the rule and in exported or shared rules (a rule without groups saves exactly as before). Drag on empty canvas draws a selection box (the right button pans); the tools at the canvas's bottom left group, align left or top, space evenly and tidy the selection or the whole rule into left-to-right columns, each one undo step.
- The logic canvas gets quick-add and zoom (internal): dragging a wire onto empty canvas opens a search listing only nodes that take it, a double click on empty canvas searches every node; the wheel zooms around the pointer (70% to 200%) with buttons, and a minimap shows for rules larger than the view.
- KubeJS script logic node types (`MaxtechLogicEvents.registerNodeTypes`) are registered by Lib's KubeJS plugin (Lib 0.45.0), so every logic host runs them, whichever mod hosts it; the group, event and spec names are unchanged, so existing startup scripts work as before. Storage adds its `notice` and `ruleRan` events to the same group. ADR-0023 records the logic engine in Lib; `docs/api/logic-addon.md` shows how a mod adds nodes, watches, actions and sensor readings.
- The logic node editor's canvas, palette, why line and read-only diagram moved from Storage into Lib (Lib 0.43.0, internal); the screen that hosts them stays in Storage. Nodes draw with the category, port types and port shape their type registered with `lib.api.logic`, so another mod's nodes show their own ports and colours. Lang keys and the palette choice file (`config/maxtech_storage-logic-editor.json`) are unchanged.
- The logic rule engine (graphs, compiler, evaluator, editor model, templates and pack readers) moved from Storage into Lib (Lib 0.42.0), internal for now. Rule templates and pack readers also load from `data/<namespace>/maxtech_lib/logic_templates` and `.../maxtech_lib/readers`; on the same file id the `maxtech_storage` folder wins. Saved rules, node ids and lang keys are unchanged.
- Screenshot mode keeps a station's sign and checklist post hidden when the server sends them again, and hides floor markers that come into view after it started.
- The showcase smoke test keeps the showroom ticking while it runs, so a station's block entities load and networks form when nobody is in the showroom (a test started from the console).
- **Api** "Kind" is now "resource type" throughout the api (Lib 0.36.0, breaking): `KindKey` is `StoredKey` (its `kind()` and `kindId()` are `type()` and `typeId()`, `KIND_FIELD` is `TYPE_FIELD`), `ResourceKind`/`ResourceKinds` are `ResourceType`/`ResourceTypes`, `UnknownResource.KIND` is `TYPE` and its `kind()` is `typeId()`, `KindHandler`/`SimulatingKindHandler` are `TypeHandler`/`SimulatingTypeHandler`, and `KindBridge(s)`, `SimulatingKindBridge`, `KindTags`, `KindInput` and `KindOutput` are `ResourceBridge(s)`, `SimulatingResourceBridge`, `ResourceTags`, `ResourceInput` and `ResourceOutput`; `MenuValues.kindTank` is `resourceTank`, `PortSettings.unknownKinds` is `unknownTypes`. Saved data, recipe JSON, KubeJS components and lang keys keep their names, so worlds and packs load as before.
- Without FTB Teams, vanilla scoreboard teams (`/team`) are Lib teams: players on one team share research and limits, a player who leaves or whose team is removed is back on their own progress, and a team added again under the same name gets its progress back. With FTB Teams installed, only FTB's teams count, as before.
- Without FTB Teams, vanilla scoreboard teams (`/team`) are Lib teams: players on one team share research and limits, a player who leaves or whose team is removed is back on their own progress, and a team added again under the same name inherits the progress its earlier members saved. With FTB Teams installed, only FTB's teams count, as before.
- **Api** `ResearchOption.offered()` (Lib 0.34.0) moved up from `CounterOption`, so player-action options can be shown as not offered too.
- A shell with frame bars draws its glass in the plane of the bars' outer faces, between the bars, instead of one bar deep; the contents sit `inset` px behind it and the label marks lie on it.
- MaxTech screens are flat: panels have a one-pixel accent edge and no bevel or accent line, slots are plain squares with a faint inset, Lib's accent is a brighter teal. Hovers fade, buttons press down, tab rows slide to the new tab and bars ease up to new values.
- The screen settings button moves to a free spot when a screen adds or moves a widget under it after opening.
- Lib's GUI icons (the toolkit's tick, cross and side-config glyphs, the demo icons, the energy overlay bolt) are redrawn as 1 px line icons.

### Added
- **Api** Status lines with nothing to say (experimental, Lib 0.53.0): a `MenuStatus` constant with an empty `translationKey()` draws nothing, no dot and no text, and is left out of narration; `MenuStatus.shown()` tells which. Constants with text draw as before.
- **Api** Tooltip header row (experimental, Lib 0.52.0): `TooltipBuilder.header(text)` is a dim title with a hairline, drawn where it is placed even with fewer than three groups, with a 3 px gap above unless it is the tooltip's first row (in an accent frame too); in a card it goes under the portrait at full width like drops. Text-only views read it as its own line.
- **Api** Tooltip drops and requirements (experimental, Lib 0.51.0): `TooltipBuilder.drop(icon, name, min, max[, chance])` is one line per drop with the item's icon, name, amount and a chance bar with its percent, drawn under a card's portrait at full width; `check(met, text)` a requirement with a new `TooltipIcon.TICK` or `CROSS` glyph, met lines dimmed. Text-only views read "Leather 0–2 (80%)" and "✔ Class III researched".
- **Api** Tooltip cards (experimental, Lib 0.50.0): `TooltipBuilder.portrait(TooltipPortrait)` draws a mob (`TooltipPortrait.entity`), an item or a block state in a box at the tooltip's top left with the name and rows to its right; `tag(text, rgb)` is text in a coloured frame, `meter(label, [value,] lit, cells, rgb)` a label with a row of cells, `chips(List<TooltipChip>)` a row of framed chips with an optional `TooltipIcon` glyph (new glyphs `CLOVER`, `COIN`, `SHIELD`). Text-only views read them as lines ("Generation: 3 / 10", "Lucky, Hardy").
- **Api** Declared research counters (experimental, Lib 0.49.0): `TreeSpec.Builder.counter(name)` declares a counter that `Research.count` keeps and saves like the others (off mode still counts nothing), even when no `CounterOption` of the loaded tree reads it; it adds up unless an option naming it keeps the highest. Read it with `ResearchState.counter(name)`.
- **Api** Dimmed menu slots (experimental, Lib 0.48.0): `MenuDefinition.Builder.slotNotes(group, type, getter)` names a `MenuSlotNote` constant per slot on the server, synced with the menu's values (`SlotNotes` reads it back). A slot whose note has a lang key is drawn under a dark shade, and its item's tooltip gets that line (with the note's argument keys) in the warn colour; the slot still takes and gives items.
- KubeJS: `MaxtechLibEvents.researchCompleted` (server), after a team completed a research entry, with the tree, entry and team ids.
- Datapacks can set balance values of every MaxTech mod with a preset config: `data/<namespace>/<modid>/balance/*.json` uses the preset JSON keys, lies over the chosen preset (later pack wins, then file name order), applies on server start and `/reload`, and loses to values edited in the server config. `custom` ignores them. Unknown keys, wrong types and values outside the config's range are ignored and logged once per reload.
- **Api** Holograms (experimental, Lib 0.47.0): `lib.api.client.hologram` draws floating see-through panels for any mod: `HologramPanel` (anchor, size, yaw and tilt or face the player, colour, scanlines, power), `Holograms.draw` (translucent backdrop with edge glow, faint scanlines and a power-up flicker, depth-tested, no light) and `HologramPainter` for the content. Client config `holograms.viewDistance` (48 blocks) and `holograms.maxPerChunk` (16 panels per chunk and frame).
- **Api** Holograms (experimental, Lib 0.47.0): `lib.api.client.hologram` draws floating see-through panels for any mod: `HologramPanel` (anchor, size, yaw and tilt or face the player, colour, scanlines, power), `Holograms.draw` (translucent backdrop with edge glow, faint scanlines and a power-up flicker, depth-tested, no light) and `HologramPainter` for the content, `Holograms.drawItem` (a spinning item render with a label strip) and `Holograms.drawChart` with `HologramChart` (eased 3D bar columns); `HologramPanel.highlighted` brightens a panel under the cursor. Client config `holograms.viewDistance` (48 blocks) and `holograms.maxPerChunk` (16 panels per chunk and frame).
- **Api** Holograms (experimental, Lib 0.47.0): `lib.api.client.hologram` draws floating see-through panels for any mod: `HologramPanel` (anchor, size, yaw and tilt or face the player, colour, scanlines, power), `Holograms.draw` (translucent backdrop with edge glow, faint scanlines and a power-up flicker, depth-tested, no light) and `HologramPainter` for the content, `Holograms.drawItem` (a spinning item render with a label strip) and `Holograms.drawChart` with `HologramChart` (eased 3D bar columns). Client config `holograms.viewDistance` (48 blocks) and `holograms.maxPerChunk` (16 panels per chunk and frame).
- **Api** List and text wires (experimental, Lib 0.46.0): `LogicPortType.LIST` and `TEXT`, `LogicList` with its `Writer`, and `NodeContext.list`, `writeList`, `setText`, `listLimit` (`text` now also reads a text input). The engine keeps one preallocated list (at most 64 entries) or text (at most 256 characters) per wire and wakes the nodes a wire feeds only when its contents changed. Built-in nodes Band, Text format, Make a list, Top of a list, Filter a list, List statistics and Check a list run in every host; saved rules are unchanged.
- Lib's logic engine carries out behaviour nodes' actions (`NodeContext.act`) after a run without error, in the order the run asked, interleaved with the core's own actions; a failed run carries out none. The engine holds no Storage node types, ops, watch kinds or services any more. An action's services are looked up once per evaluator, and a run that asks for nothing skips the action flush.
- **Api** `NodeSettingsView.number` now reads a yes/no setting as 1 or 0.
- **Api** Logic watches (experimental, Lib 0.44.0): a mod registers `LogicWatchKind`s with `LogicRegistry` and declares what a node watches with `LogicNodeType.Builder.watch(LogicWatch)` (kind, item and label inputs, name and number from settings); the host wakes the node when a watch changes. `NodeContext` reads them (`watched`, `signalled`, `signalAmount`, `signalText`, `passSignalItem`) and adds `isSet`, `isUsed` and `explain`; `NodeBehaviour.matters` lets the host skip a run a new value cannot change. `NodeAction.replaces` and `sameTarget` make a later setting of the same target win in an `ActionBatch`. Lib's engine runs every behaviour node.
- **Api** `lib.api.logic` (experimental, Lib 0.41.0): mods register logic node types (`LogicNodeType.builder`: id, ports and the `PortShape` a node's settings pick, settings, palette category, lang keys, cost, memory and action points, and a `NodeBehaviour` run with a `NodeContext` that reads inputs, settings, `NodeKey`s and labels, tells wired inputs apart, offers the host's services through `LogicServices` and asks for `NodeAction`s the host carries out after the run; `LogicServiceMap` and `ActionBatch` help hosts) and `SensorReading`s (one number read from a block, no network needed) with `LogicRegistry` during mod construction; Lib freezes it at its common setup. Bare node ids are reserved for Storage's built-in nodes (`maxtech_storage`), every other mod's ids are `namespace:path`. The registry is the one id space for node ids: Storage's node types under their saved bare ids and packs' script nodes register there, so a clash with another mod's node fails at registration; no host runs other mods' nodes or readings yet. `AccentFrame` and `StatusPalette` moved into `lib.api.client.gui`.
- **Api** Shared screen widgets (experimental, Lib 0.40.0): `AccentDropdown` (click opens the options with the current one ticked, one click picks, the wheel still steps), `StatusLine` (a state strip, the main reason with a count, click opens the details), `Popover` (one overlay drawn above the screen that gets clicks and Escape first), `RowLayout` (rows placed by measured width and gap, a short row shared so the widest pieces give way, frames sized to the window), `Accent.ROW` (12 px) and `Accent.ROW_TWO` (22 px) for list rows, and `InfoFormat.age` ("now", "2m ago"). `LayoutCheck` reports widgets and runs of text less than 2 px apart, and the dev layout check includes the text a screen draws.
- **Api** GUI themes and motion (experimental, Lib 0.39.0): `GuiTheme` (dark, light, high contrast) with its `Palette`, `Accent.palette()`, `Accent.theme()` and `Accent.theme(AccentTheme)` (a mod's theme fitted to the GUI theme), `GuiMotion` (full, minimal, off) and `Motion` (durations, ease-out, `Fade`, `Tween`); `Accent.well`, animated `Accent.face`/`button` overloads and `AccentTag.ink`. The widgets read colours every frame, so screens built on them follow the theme. Client config `gui.theme` and `gui.motion`, also set from a small settings button on every MaxTech screen (above the panel's top right corner, or the nearest spot that covers no widget).
- **Api** `PadZone.PLATFORM` (Lib 0.38.0): the showcase's machinery platform is a zone a station places cables into, so machinery on the platform joins the cables in the floor; the layout check reports holes in it.
- **Api** `lib.api.showcase` (experimental, Lib 0.37.0): mods register showcase areas and stations (`Showcases`, `ShowcaseStation`: version, title and sign line, required mods, a build script, checklist steps with optional smoke-test checks, items to give, one or two camera spots). Lib builds them on pads of one template (`PadTemplate`, `PadZone`: sign and checklist post at the front, controls, inputs, outputs, a raised machinery platform, cables in the floor; area floor colours; numbered floor markers and item frames through `StationPad`) in a showroom hall in its own void dimension (`maxtech_lib:showroom`, always noon). `/maxtech showcase` (list, build, goto, reset, test, leave) and the showcase key (K) open a menu with search, mod filters, "new" marks per player, smoke-test results and screenshot mode (camera spots, the station's signs hidden for the player taking shots only, hidden HUD, capture; batch capture in dev builds); a checklist panel on each pad ticks steps per player, resets the station, gives its items and copies a report line. Ops and players in creative only. `Showcases.checkLayout` checks a station against the template for GameTests.
- Thaumaturge's essentia as a resource type (`maxtech_lib:thaumaturge_essentia`, only with Thaumaturge): keyed by aspect, with the aspects' tags, moved by ports and storage buses through Thaumaturge's essentia storage capability only (never its aspect container), simulated first since its transactions cannot join Lib's. Void jars are never inserted into, and storage holding another aspect is refused.
- Ars Nouveau's Source as a resource type (`maxtech_lib:ars_source`, only with Ars Nouveau): one key counted in Source, moved by ports and storage buses through Ars' Source capability (jars, Source-using machines, sourcelinks and relays), simulated first since Ars has no transactions.
- **Api** `TreeSpec.Builder.legacyImport` and `LegacyImport` (experimental, Lib 0.35.0): a tree reads the progress its mod saved on its own before moving to Lib, once, into a world without a Lib save of the tree. The legacy teams are kept in the tree's save until their members are looked up; each member's team then takes their legacy team's progress (entries and seen sets united, the highest counters, points and tokens added), once per team, with the tree's renames and gated entries. A failed import is tried again on the next start. Storage's research uses it.
- The Cable Layer (`maxtech_lib:conduit_layer`, moved from Storage) lays runs of any MaxTech cable or tube. Use on two blocks shows the run as ghosts with its piece count, a third use lays it. Its menu picks the path (shortest, straight lines with corners, along floors and walls) and the route (surface; deep at a set depth of 1 to 8 blocks, where dug blocks drop as mined (stone gives cobblestone, ores their raw ore); covered, in the top block of the ground, which stays on the cable as its facade). It picks up a run of connected cables between two clicked ones, and a sneak-use takes back the last run's pieces and covered blocks (dug blocks are not put back, and costs are not refunded); cells the world refuses stay for a later undo. Pieces come from the inventory; runs are at most `conduitLayer.maxLength` blocks. Dug blocks go through the player's block break event, so claims apply; blocks with a block entity, unbreakable blocks, fluids and one part of a door, tall plant, bed or extended piston are never dug.
- **Api** `lib.api.multiblock` client side (experimental, Lib 0.33.0): a connected-texture model (`"loader": "maxtech_lib:connected"`, 16 frame sprites by edge mask, inner corners drawn from the lone sprite, an optional `unformed` texture) on which only members of the same formed multiblock connect; a type built with `connectedTextures()` has Lib keep the members' six connection bits in their block states (`MultiblockConnections`, with an optional `formed` property) or in a block entity that is a `MultiblockConnections.Holder`. `MultiblockPreviews` shows a registered type's nearest multiblock while a player holds one of its blocks: members outlined, the growth frontier of a `FreeFormPreview` as green or amber ghosts and the first `Need` line in the action bar.
- The Cable Layer (`maxtech_lib:conduit_layer`, moved from Storage) lays runs of any MaxTech cable or tube. Use on two blocks shows the run as ghosts with its piece count, a third use lays it. Its menu picks the path (shortest, straight lines with corners, along floors and walls) and the route (surface; deep at a set depth of 1 to 8 blocks, keeping the dug blocks; covered, in the top block of the ground, which stays on the cable as its facade). It picks up a run of connected cables between two clicked ones, and a sneak-use takes back the last run with its pieces and dug blocks. Pieces come from the inventory; runs are at most `conduitLayer.maxLength` blocks. Dug blocks go through the player's block break event, so claims apply; blocks with a block entity, unbreakable blocks and fluids are never dug.
- **Api** `lib.api.research` sync and tools (experimental, Lib 0.34.0): `ResearchView` and `ResearchAction` (a research screen's view and button ids) with `ResearchMenuSync`, the server half of a mod's research menu, which sends a view only while the menu is open and the team's progress changed; `UnlockSnapshot`, each tree's completed entries, sent on login, team change, completion and mode change, and `UnlockSnapshots`, the client's display-only answers for tooltips and recipe viewers; `ResearchNotesItem` and `SkipTokenItem` for a mod to register under its own ids, and `ResearchLootModifier` (NeoForge api) that puts one into vanilla chest loot; `Research.grant`, `revoke` and `reset`; `ResearchTrees.modeChanged`, which wakes every waiting machine when a tree's research turns off. A tree's `advancementPoints` are paid the first time a team member earns a displayed advancement, and a player's team is looked up again when they log in.
- `/maxtech research grant|revoke <players> <tree> <entry>` and `/maxtech research reset <players> <tree>` for game masters and quest mods.
- **Api** `lib.api.conduit.layer` (experimental, Lib 0.32.0): `ConduitLayers` takes a mod's `LayerSource` (a store a layer can be linked to, such as Storage's network) and `LayerCost` (a price per piece and per dug block, such as Storage's MU).
- **Api** `lib.api.multiblock` in levels (experimental, Lib 0.31.0): `Multiblocks` keeps each level's multiblocks in an index filled from the cores' saved member lists as they load, with hooks for member blocks (`onPlace`, `onRemove`, `tick`): a placed block joins or merges into the oldest at once, a break refills on the core's next block tick, once per tick, and nothing else ticks. A core's block entity saves its multiblock with a `MultiblockCore` (members, dark members, placed time, last limit, the state through `MultiblockType.Builder.saveState`, versioned); an unloaded core's multiblock is inactive, and members broken meanwhile leave when it loads. Split parts now fire `formed`, merges and fills read the limit with the new members, and the last designated core's parts are reported as removed.
- **Api** `lib.api.research` (experimental, Lib 0.30.0): a research engine for any MaxTech mod. A mod registers a tree (`TreeSpec`, `ResearchTrees.register`) as a synced datapack registry of entries with `requires`, `any_of` options (built-in `points`, option types the tree registers, `CounterOption`s completed by counting) and `unlocks`; `"enabled": false` drops an entry and opens what it grants. Progress is per Lib team (or per player), saved per tree as `maxtech_lib_research_<namespace>_<path>.dat` with a version stamp. A `Gate` checks an unlock for a machine's owner or a player with one map read and a bit test; `Waiters` wakes only the machines waiting on a gate when their team completes an entry granting it or a member changes team. Not used by Storage yet.
- **Api** `lib.api.multiblock` (experimental, Lib 0.30.0): multiblock types (`MultiblockType`, built with `FreeForm.builder`: member rule, designated or elected core, join rule, size limit and ceiling, `MultiblockLogic` events), the `Multiblock` view and `ConnectedFaces`, the connected-texture maths of Storage's controller and CPU blocks. The engine joins, merges into the oldest, splits and darkens members over the limit; hooking it into levels follows.
- **Api** `lib.api.net.Payloads` (experimental, Lib 0.29.0): register a mod's play payloads in either direction and send them to a player, the server or the players tracking a chunk, without the loader's networking.
- **Api** `lib.api.save` (Lib 0.29.0): `SaveInput` and `SaveOutput` (stable), the saving views every api `save`/`load` method now takes, and `SaveViews` (experimental) to make them from the game's views and back.
- **Api** `lib.api.client.gui.input.ButtonPress` (experimental, Lib 0.29.0): what pressed a button, with its modifier keys.
- **Api** `KindBridge.item` (experimental, Lib 0.28.0): a kind's handler inside a container item; `SimulatingKindBridge.withItems` gives a bridge one from an item capability, and the Mekanism chemical bridge reaches Mekanism's chemical tanks and other chemical items.
- Mekanism's chemicals as a resource kind, `maxtech_lib:mekanism_chemical` (with Mekanism 10.7.19 or later), with Mekanism's chemical tags and its icons and colours.
- Lib's transfer ports move Mekanism's chemicals to and from Mekanism's blocks, Mekanism's side last, counting only what it really moved; a chemical a Mekanism block gives by mistake goes back to it.
- **Api** `KindBridge.faces` (experimental, Lib 0.28.0): which faces of a block let a kind in or out by its own configuration, without moving anything; `SimulatingKindBridge.of` takes it as a `FaceHint`, and the Mekanism chemical bridge reads Mekanism's side configuration.
- **Api** `SimulatingKindHandler` and `SimulatingKindBridge` (experimental, Lib 0.28.0): a mod's handler with only simulate/execute calls (or only executing ones) as a `KindHandler`, with amounts clamped to a limit (`INT_LIMIT` for `int` handlers). `KindHandler.mode()` says whether a handler is transactional, simulates or only executes; a handler that is not transactional counts as execute-only unless it overrides `mode()`, and its default simulate methods now report the amount asked as an upper bound instead of executing in a nested transaction.
- **Api** `lib.api.upgrade` (experimental, Lib 0.26.0): upgrade kinds (`UpgradeKind`: tiers, a value per tier from the mod's config, additive stacking by bonus above a neutral value or by sum, an optional cap), cards (`UpgradeCard`) and a block entity's upgrade slots (`UpgradeSlots`: accepted kinds and tiers, an item filter, a cached total per kind summed again after a slot change, a load or a config reload; tooltip lines for cards and totals through `TooltipBuilder`).
- **Api** `lib.api.team` (experimental, Lib 0.25.0): `Teams` maps a player to a team id through registered `TeamSource`s (highest priority first, then registration order), tells `TeamListener`s when a player's team changes, and puts a player no source knows on a team of their own whose id is never the player's UUID. FTB Teams is the built-in source: parties and server teams count, its player teams don't, and its team changes reach the listeners.

### Deprecated
- **Api** `Accent`'s colour constants (`TEXT`, `LABEL`, `SLOT`, ... ; Lib 0.39.0) hold the dark theme's values only: read `Accent.palette()` or `Accent.theme()` every frame instead. `AccentStatus` and `AccentToast.Kind` colours now follow the theme.
- **Api** `StackKey` (Lib 0.27.0): use `KindKey` with `ResourceKinds.ITEM` or `ResourceKinds.FLUID`; `ItemKey` and `FluidKey` stay as their keys. Removed at the next Lib major.

### Changed
- **Api** Breaking (Lib 0.29.0): `ConduitState`, `ItemSlots`, `ResourceTank`, `TransferPort`, `MachineProcess` and `RedstoneControl` save to a `SaveOutput` and load from a `SaveInput` instead of the internal 1.21.1 stand-ins `ValueOutput`/`ValueInput`; wrap the game's views with `SaveViews.output`/`SaveViews.input`. `AccentButton.dynamic` passes a `ButtonPress` to its action instead of an `InputWithModifiers`. No stable api type names a `lib.shim` type any more (ADR-0020).
- **Api** Save versions moved from the internal `lib.save` into `lib.api.save` (experimental, Lib 0.29.0): `SaveFormat` and `MigrationStep`; `SaveFormat`'s view methods take `SaveInput`/`SaveOutput`.
- **Api** `ItemOutput` is experimental (Lib 0.29.0): its item is the 1.21.1 stand-in `ItemStackTemplate`.
- The build fails when Storage or Farms calls an `@ApiStatus.Internal` member of Lib's api (`checkInternalApiUse`), except for calls on the allowlist with their reason.
- **Api** `InfoFormat` moved from the internal `lib.info` into the stable `lib.api.info` (Lib 0.24.0), unchanged. Storage now registers through `lib.api.registry` instead of `lib.platform`'s registry types.

### Fixed
- The server could freeze when a datapack reload applied balance values while the config file was being reloaded from disk (the two waited on each other).
- A designated multiblock core that unloaded from a conflict takes itself back when it is placed again through the place hook, as types that save nothing do on load; before, it stayed a plain part of the other core's multiblock.
- A research tree's index no longer keeps its registry alive after a world closes.
- Saved data that goes through `LegacySavedData` (Storage's cells and every other MaxTech file; Farms has none yet) keeps its previous good save as `<name>.dat.bak` (a hard link, else a copy, made on the IO worker right before the write; a file that could not be loaded never becomes the backup). A missing file, or one that cannot be loaded whole, loads from the backup with a warning; the broken file is copied to `<name>.dat.broken-<time>` (was `.unreadable`) before the first save and never deleted. The write itself stays atomic (temp file, fsync, rename) and runs on NeoForge's IO worker as before. `LegacySavedData.computeIfAbsent(storage, ...)` now takes the storage's folder and registries; the internal shim `CodecSavedData` hands its saves to Lib's writer and gains the state accessors Lib uses.

## [0.22.0] - unreleased

### Changed
- **Api** Lib 0.22.0 is built for Minecraft 1.21.1 and NeoForge 21.1 (Java 21) instead of 26.1.2. Lib's api types keep
  their names and signatures, but the Minecraft and NeoForge types they name are 1.21.1's; where 1.21.1 lacks a 26.1
  type, Lib's compatibility layer stands in with the 26.1 name under `dev.silencebound.maxtech.lib.shim` (transfer
  api, saving's `ValueInput`/`ValueOutput`, GUI input events, GameTest registration, vanilla helpers). Those packages
  are internal, not api, and may change in any release; addons that name them, as the api's signatures force for the
  transfer types, recompile against each Lib minor. The vendored transfer api (`lib.shim.transfer`, LGPL-2.1-only)
  ships as a nested jar in Lib's jar; the api and sources jars carry its licence and notice. Not on 1.21.1: Lib's JEI
  plugin for machine recipes, the guide website export and the screenshot harness.

### Fixed
- Addon conduits with a look (Farms' lab tube) drew as the missing model on 1.21.1: Lib served the 26.1 block state format. It now serves a block state naming `<modid>:block/<name>` and that block model with the conduit loader, and no longer serves `items/<name>.json`, which 1.21.1 does not read.
- `ConduitItemModels.shell` draws the item at 0.65 in GUI views instead of 0.9, so the full-length tube piece no longer fills the slot.

## [0.21.0] - unreleased

### Added
- **Api** `NetworkManager.unload(ServerLevel)` (`@ApiStatus.Internal`, Lib 0.23.0): Lib calls it when a level unloads, so that level's networks are dropped. Addons need not call it.
- **Api** Item filter editor for toolkit menus (experimental, Lib 0.21.0): `SlotFilter<K>` (new package `lib.api.filter`) holds ghost slots and tag slots in a fixed shape with allow/deny and a components flag, matches without allocating and saves with `SlotFilter.codec(kind, slots, tags)`, keeping items whose mod is gone. `MenuDefinition.Builder.filter(slots, tags, getter, setter)` returns a `FilterValue`, `Layout.filter(value, columns)` shows it: click a ghost slot with an item to name it, right-click to clear; tag slots step through the carried item's tags; two toggles. The server checks every edit against the shape and its own copy of the cursor, keeps components only while the filter matches them and refuses components over 2 KB. JEI drags onto ghost slots work through a new serverbound payload. `MenuValueView.filter`, `MenuValues.Reader.filter` and the `MenuTesting.Session` filter methods are new interface methods, and `Layout.Filter` is a new layout record, so exhaustive switches over `Layout` need a case for it. The toolkit demo machine has a filter.

### Fixed
- A machine whose step the scheduler budget deferred lost the MU the network delivered on the skipped tick, so a busy server's machines used more energy per recipe; `MachineProcess` now counts the flow of every tick, and MU a run got beyond its need goes to the next run (saved as `paid`).

## [0.20.0] - unreleased

### Added
- **Api** `MachineProcess.Builder.recipeAdjuster(UnaryOperator<MachineRecipe>)` and `MachineRecipeLookup(type, adjuster)` and `MachineRecipeViews.register(type, machine, adjuster)` (experimental, Lib 0.20.0): a machine changes each recipe of its type before it is matched, so a mod's config sets a recipe's amounts, duration or energy while the recipe data still says what is made. The adjuster runs on lookups only (input or mode changes), a changed config applies from the next one, and recipe viewers show the adjusted numbers.

## [0.19.0] - unreleased

### Added
- **Api** `PerfBudget` moved from the internal `lib.neoforge.perf` to the NeoForge api, `lib.neoforge.api.perf` (experimental, Lib 0.19.0), so addons on the api jars write `perf_*` GameTests with the same budgets, retry and busy-machine rules. Code that imported the old package imports the new one; nothing else changed.

## [0.18.0] - unreleased

### Added
- **Api** Tooltip previews and comparison (`lib.api.text`, experimental, Lib 0.18.0): `TooltipBuilder.preview(stacks, kinds)` draws up to 12 `TooltipStack`s (items or fluids) six to a row with short amounts and "+N more" (text views: a "name: amount" line each); `comparesAs(group)` with `compare(stat, value[, higherIsBetter])` on a row shows, while the player holds another item of the group on the cursor or in the main hand, the signed difference after that row in green or red and a dim "Compared with held" line. New section `TooltipSection.CONTENTS` between stats and state, so exhaustive switches over `TooltipSection` need a case for it; `TooltipLayout.Row` gained `Preview`.

## [0.17.0] - unreleased

### Added
- **Api** Recipe viewers and scripts for machine recipes (`lib.api.recipe`, experimental, Lib 0.17.0): `MachineRecipeViews.register(type, machineItem)` gives a `MachineRecipeType` a JEI category (title `recipe_category.<mod>.<type>`, the machine as icon and catalyst, item and fluid slots, MU per tick, duration, total, mode, chance and catalyst tooltips) and syncs its recipes to clients, with no JEI code in the mod; `MachineRecipeType.all()` lists every defined type. Lib's KubeJS plugin registers a schema for every `MachineRecipeType` (`event.recipes.<mod>.<type>(duration)` plus `.energyPerTick`, `.inputs`, `.tankInputs`, `.outputs`, `.tankOutputs`, `.mode`). Storage's JEI pages now use the same category class; they look as before.

## [0.16.0] - unreleased

### Added
- **Api** Tooltip builder (`lib.api.text`, experimental, Lib 0.16.0): `Tooltips.builder([theme])` with `section`, `line`, `stat` (icon line, or label and right-aligned value), `bar` (storage, energy, progress), `fluidBar`, `state`, `tier` and `detail(SHIFT|CTRL, ...)`, then `appendTo(lines)` from `appendHoverText`. Text-only views get every row as a plain line; the drawn tooltip shows groups in a fixed order (headers with three or more groups), glyph icons, bars under their line, tier pips, a "Hold Shift for details" hint and, with a theme, the accent frame. New client option `tooltips.accentFrame` (on).
- **Api** `MachineProcess` (`lib.api.machine`, experimental, ADR-0019): a machine's working loop, composed into its own block entity. It runs `MachineRecipeType` recipes as one scheduler task that sleeps without a recipe, with full outputs, without energy and while redstone keeps it off; a run starts only with room for every output (chance outputs included), pays its `energy_per_tick` through an `EnergyEndpoint` consumer, and finishes in one transaction that takes the inputs and puts out every output or nothing. Progress, recipe and mode are saved; a recipe gone after a reload resets the run and keeps the items. `MachineStatus` is the `MenuStatus` it reports, with Lib's English names. See `docs/api/machine-process.md`.
- `/maxtech_lib profile [seconds]` and `/maxtech_lib profile stop` (permission level 2): samples Lib's level schedulers and networks for 10 s by default (up to 300) and prints scheduler and network time per tick, scheduler time by mod, the ten most expensive task classes and network types, the largest networks and the total task runs. Off, it costs one static read per task run. Internal hooks for it: `TaskScheduler.setRunListener`, `NetworkType.types()`, `NetworkManager.existingGraph`, `NetworkGraph.isProfiling()`/`acquireProfiling()`/`releaseProfiling()`, `LevelTasks.acquireProfiling()` (all `@ApiStatus.Internal`).
- **Api** Side config for transfer ports (`lib.api.menu`, experimental, ADR-0016 and ADR-0018 amendments): `MenuDefinition.Builder.port(getter, kinds...)` returns a `PortValue` (face modes and allowed modes per kind, the host's facing and block state), `Builder.sideConfig(port, kinds...)` adds a standard side tab and `Layout.faces(port, kinds...)` the same node in a panel: a rotatable block preview and one block net of face buttons per kind, named relative to the facing (`RelativeFace` in `lib.api.transfer`), push orange, pull blue. The server applies a clicked mode only when the port allows it for the kind; `MenuTesting.Session.pressFace` clicks one in GameTests. `Layout.Faces` is a new layout record, so exhaustive switches over `Layout` need a case for it. The toolkit demo machine faces the player and has a port with the tab.
- **Api** Side config for transfer ports (`lib.api.menu`, experimental, ADR-0016 and ADR-0018 amendments): `MenuDefinition.Builder.port(getter, kinds...)` returns a `PortValue` (face modes and allowed modes per kind, and the host's facing), `Builder.sideConfig(port, kinds...)` adds a standard side tab and `Layout.faces(port, kinds...)` the same node in a panel: one block net of face buttons per kind, named relative to the facing (`RelativeFace` in `lib.api.transfer`), push orange, pull blue. The server applies a clicked mode only when the port allows it for the kind; `MenuTesting.Session.pressFace` clicks one in GameTests. `Layout.Faces` is a new layout record, so exhaustive switches over `Layout` need a case for it. The toolkit demo machine faces the player and has a port with the tab.
- **Api** Machine recipes (`lib.api.recipe`, experimental, ADR-0019): `MachineRecipeType.define(modId, name, shape)` registers a machine's recipe type, serializer and recipe book category through the mod's registrars; `MachineRecipe` holds item inputs (`ItemInput`, `c:` tags, counts, catalysts), tank inputs of any resource kind (`KindInput`, exact resource or kind plus tag, with an amount), item outputs with a chance (`ItemOutput.roll`), tank outputs (`KindOutput`), `energy_per_tick`, `duration` and an optional `mode`. The JSON codec checks each recipe against the type's `MachineRecipeShape` (slots and tanks per side, modes); a recipe that does not fit or names an unknown item, fluid or kind is logged and skipped. `MachineRecipeLookup` finds a machine's recipe and remembers the last one; `MachineRecipeBuilder` writes recipes in datagen. `KindTags` (`lib.api.resource`) holds each kind's tag test, which port filters and recipe inputs share. See `docs/api/lib-1.0.md`.
- **Api** Machine recipes (`lib.api.recipe`, experimental, ADR-0019): `MachineRecipeType.define(modId, name, shape)` registers a machine's recipe type, serializer and recipe book category through the mod's registrars; `MachineRecipe` holds item inputs (`ItemInput`, `c:` tags, counts, catalysts), tank inputs of any resource kind (`KindInput`, exact resource or kind plus tag, with an amount), item outputs with a chance (`ItemOutput.roll`), tank outputs (`KindOutput`), `energy_per_tick`, `duration` and an optional `mode`. The JSON codec checks each recipe against the type's `MachineRecipeShape` (slots and tanks per side, modes); a recipe that does not fit or names an unknown item, fluid or kind is logged and skipped. `KindTags` (`lib.api.resource`) holds each kind's tag test, which port filters and recipe inputs share. See `docs/api/lib-1.0.md`.
- **Api** Guides for every MaxTech mod (experimental): `Guides.register(modId)` (`lib.neoforge.api.guide`) declares
  the mod's GuideME guide `<modid>:guide` with Lib's `<Config>` tag and the website export's rewrite, and an item
  implementing `GuideBook` (`lib.api.guide`) opens its guide when used. Neither names a GuideME type. GuideME
  (26.1.15-beta, LGPLv3/MIT/Apache 2.0) is now a required dependency bundled in Lib's jar (jar-in-jar); it moved here
  from Storage (ADR-0014 amendment). `<Config>` reads any mod's `GuideConfigValues` (a key without a namespace names
  the page's mod). Mods with guide pages get hot reload in `runClient` and `runExportGuide`, `createGuideWebsite` and
  `serveGuideWebsite` from the build.
- **Api** Menu server actions (`lib.api.menu`, experimental, ADR-0016 amendment): `MenuDefinition.Builder.cycle(enumValue, setter)` returns a `CycleAction` over an enum that implements the new `MenuChoice`, and `Layout.cycleButton(action, key, width)` shows it as an Accent button that asks the server for the next (left click) or previous (right click) choice, with a tooltip and narration. The server takes only constants of the enum while the menu is open; `MenuTesting.Session.pressCycleButton` clicks one in GameTests. `Layout.CycleButton` is a new layout record, so exhaustive switches over `Layout` need a case for it.
- **Api** `RedstoneMode` (always, high, low, pulse, never) and `RedstoneControl` (`lib.api.machine`, experimental, ADR-0019): a machine's redstone mode, read on neighbour updates without ticking, with `allowsRun()`, `consumePulse()` (one run per rising edge, up to 8 waiting), a wake callback and saves that keep the mode, the reading and the waiting pulses. Lib ships the modes' English names and hints. The toolkit demo machine has a redstone button.
- **Api** `Handlers.machineItems`, `machineTank`, `insertAll`, `extractAll` and `Handlers.MachineTank` (`lib.neoforge.api.inventory`, experimental): a machine's own transactional access to its `ItemSlots` and `ResourceTank`s, so one step (inputs drained, results put out) commits or rolls back whole. `machineItems(slots)` and `machineTank(tank)` ignore slot roles but keep filters, limits and capacity; `insertAll`/`extractAll` move a list of stacks in a nested transaction and refuse a partial fit; change listeners run on the root commit only, once per touched slot or tank, and unknown items, unknown tank contents and overflow are never touched. See `docs/api/lib-1.0.md`.
- **Api** `ConduitLook.Shell.withFrameBars()` (block state field `frame_bars`, experimental): a shell's borders become solid bars on every edge of the tube's outer box, all twelve of a bend's or branch's core included, with the glass between them, flush with their outer faces. Flat border lines seen through clear glass looked like they floated; bars on the far side read as the back of the frame. `Shell` gained a seventh record component, `frameBars`; the four- and six-argument constructors stay.
- **Api** `ConduitLook.Shell.withBarTexture(Identifier)` (block state field `bar_texture`, experimental): a shell's border lines, rims, bars and collars show a sprite, projected onto the block and turned to run along each bar, tinted with the border colour, instead of a flat colour. `Shell` gained an eighth record component, `barTexture` (an `Optional`, empty: flat; `withoutBarTexture()` goes back to flat); the seven-argument constructor stays.
- **Api** `ConduitLook.Shell.withTierStripe(int)` (block state field `tier_stripe`, `#rrggbb`, experimental): with frame bars, a flat 1 px stripe in that colour on the glass beside every bar and collar, so tiers of one pipe look different without a new shape. `Shell` gained a ninth record component, `tierStripe` (an `Optional<Integer>`, empty: none); the eight-argument constructor stays. Shells without it draw exactly as before.
- **Api** `ConduitParts.itemPiece(Shell, ConduitType)` and `ConduitItemModels.shell(ItemModelGenerators, ConduitEntry, Shell)` (NeoForge api, datagen, experimental): a shell conduit's item model as a straight east-west piece of the tube, built from the block model's glass, frame bars and tier stripes with both ends closed like an open end, instead of a flat item that looked like a glass pane.
- Dev only: `/maxtech_lib_demo pipes [clear]` (GameTest source set) builds a labelled showcase of shell pipe looks next to the player: the picked look (smoky glass, plain 1 px bars, tier stripe) in tiers 1 to 4, bar colours, glass tints, bar thickness, bar patterns and tier markings.
- **Api** `Layout.value(value, key, width, shownWhenNonZero)` (`lib.api.menu`, experimental): a value line that is drawn and narrated only while a synced `IntValue` is not 0; its box stays in place when hidden. See `docs/api/gui-toolkit.md`.
- **Api** `MenuTesting` (`lib.api.menu`, experimental, GameTests only): opens a `MenuDefinition` for a mock server player with its values payloads captured, reads the server's and the client's `MenuValueView`, presses a tank's bucket button and shift-clicks slots, so addons can test their menus; `toolkit_api_*` GameTests use it. See `docs/api/gui-toolkit.md`.
- Docs: `docs/api/gui-toolkit.md` shows how to build a screen with the toolkit; a dev-only demo machine (`/maxtech_lib_demo toolkit`, GameTest source set) and `toolkit_api_*` GameTests use it through the api.

### Changed
- **Api** Lib 0.22.0 is built for Minecraft 1.21.1 and NeoForge 21.1 (Java 21) instead of 26.1.2. Lib's api types keep
  their names and signatures, but the Minecraft and NeoForge types they name are 1.21.1's; where 1.21.1 lacks a 26.1
  type, Lib's compatibility layer stands in with the 26.1 name under `dev.silencebound.maxtech.lib.shim` (transfer
  api, saving's `ValueInput`/`ValueOutput`, GUI input events, GameTest registration, vanilla helpers). Those packages
  are internal, not api, and may change in any release; addons that name them, as the api's signatures force for the
  transfer types, recompile against each Lib minor. The vendored transfer api (`lib.shim.transfer`, LGPL-2.1-only)
  ships as a nested jar in Lib's jar; the api and sources jars carry its licence and notice. Not on 1.21.1: Lib's JEI
  plugin for machine recipes, the guide website export and the screenshot harness.
- The Accent style's background is a bit darker (owner request): `Accent.GRAPHITE` 0xFF25292D to 0xFF1C2023, `BEVEL` 0xFF343A3F to 0xFF2C3135 and `SLOT` 0xFF15181B to 0xFF101215, so slots stay darker than the panel and the bevel still reads; TEXT and LABEL on the panel stay above 4.5:1.
- **Api** `Layout.Value`'s canonical constructor gained a fourth component, `@Nullable IntValue shownWhenNonZero`
  (null: always shown); code that built `new Layout.Value(value, key, width)` directly passes `null` or uses
  `Layout.value(...)`, and record patterns on `Layout.Value` take four components.
- **Api** The Accent widget set is api (`lib.api.client.gui`, client only, experimental, ADR-0016): `Accent`,
  `AccentButton`, `IconButton`, `Icon`, `AccentPanel`, `AccentInset`, `AccentRow`, `AccentReadout`, `AccentTag`,
  `AccentStatus`, `AccentTabRow`, `AccentToast`, `ScrollBar`, `TextScale`, `TextFit` and `LayoutCheck` moved from
  `lib.client.gui`, `lib.client.gui.accent` and `lib.text` with the same names and drawing, so addons on the api jar
  draw the same look; `TextScale` gained an internal setter for the text size option, and `TextFit`, which is pure
  Java, lives in `lib.api.text`. Side tabs, `ScreenComponents` and the editor pieces stay internal.
- **Api** `ConduitContents` holds a resource of any kind (`Optional<KindKey<?>> resource`) instead of a fluid; build
  fluid contents with `ConduitContents.ofFluid`, read them with `fluid()`. Fluid contents save as before; contents of
  other kinds save their kind and key, are not drawn yet, and load empty when their kind's mod is gone.
  `KindKey.STREAM_CODEC` is now `CLIENTBOUND_STREAM_CODEC`.
- **Api** Tank menu values and `AccentTank` take any resource kind: `MenuValues.Builder.resourceTank` (a `KindKey` of any
  kind) and `tank(kind, ...)` (one kind, by getters or over a Lib `ResourceTank`) next to the fluid `tank`;
  `MenuValueView.resource` reads any tank, `fluid` only fluid tanks. Unknown contents arrive as `UnknownResource` and
  the gauge shows them as "Unknown" with the saved amount. `AccentTank`'s new constructor takes kind keys and draws
  with the kind's `ResourceLook` (only the well for a kind without one); amounts show in the kind's unit.
  `MenuValueView.kind(TankValue)` gives the declared kind (null for any kind) so a screen can pick the empty unit;
  `ResourceTank.unknownAmount()` (default 0) lets the menu show the saved amount of any tank's unknown contents.
- **Api** Conduit contents of any resource kind are drawn, with the kind's client look: `ResourceLook` and
  `ResourceLooks` (`lib.api.client.resource`, client only, experimental) give a kind its sprites, tint, name and
  light; `FluidLook` is now the fluid kind's look (registered by Lib, `FluidLook.install` is gone). Packed contents
  hold a session look index instead of the fluid's registry id: `ConduitContents.packed()` and `packedFluidId` are
  replaced by Lib's own packing and `packedLookIndex`.

### Fixed
- A dimension unloaded while the server ran stayed in memory until the server stopped: Lib's task and energy schedulers and network managers were dropped only at server stop. All of Lib's per-level state now lives in one holder that drops a level's state when the level unloads.
- Addon conduits with a look (Farms' lab tube) drew as the missing model on 1.21.1: Lib served the 26.1 block state format. It now serves a block state naming `<modid>:block/<name>` and that block model with the conduit loader, and no longer serves `items/<name>.json`, which 1.21.1 does not read.
- `ConduitItemModels.shell` draws the item at 0.65 in GUI views instead of 0.9, so the full-length tube piece no longer fills the slot.
- A machine whose step the scheduler budget deferred lost the MU the network delivered on the skipped tick, so a busy server's machines used more energy per recipe; `MachineProcess` now counts the flow of every tick, and MU a run got beyond its need goes to the next run (saved as `paid`).
- Saved data written by a 1.21.1 world loads after the upgrade to 26.1: `LegacySavedData.computeIfAbsent` (`lib.save`,
  internal) reads `<namespace>_<path>.dat` from 1.21.1's data folder when the 26.1 file is missing, writes the new file
  and renames the old one to `.dat.migrated`.
- A client with Lib but no mod that adds conduit blocks (Lib alone, or Lib with Farms) crashed at startup: the
  facade tint extension was registered with no blocks, which NeoForge refuses.

### Added
- Transfer ports move items: `TransferPorts.Builder.build()` makes a port over `ItemSlots` buffers that pushes into
  and pulls from the blocks beside it, sleeping until something changes; ports with fluid, energy or other tank
  buffers still throw `UnsupportedOperationException`. A port always saves its settings, defaults included.
- **Api** Transfer ports move fluids and tanks of any kind with a `KindBridge`: `tank(ResourceTank, modes)` and
  `fluids(FluidTank, modes)` no longer throw, at up to `transfer.fluidPerOp` per operation; a handler without
  transactions is touched last and only what it really moved counts. A port's block must expose the kind's
  capability on its pulling faces for neighbouring ports to push into it.
- **Api** Transfer ports move energy: `energy(EnergyEndpoint, modes, onChange)` (a standalone buffer endpoint) no
  longer throws and pushes FE into and pulls FE from the FE handlers beside it at the configured FE rate, up to
  `transfer.energyPerOp` MU per operation. The fraction of one MU a conversion leaves is kept for the next operation
  and saved with the port; less than 1 MU is dropped when the FE rate changes or the port is removed. `energy`
  gained the `onChange` listener (mark the block entity changed there), since the port changes the endpoint's
  stored energy directly.
- **Api** `TransferPorts.builder()` takes no `TaskGroup`: a port runs in Lib's transfer group of the level it starts
  in, or in the owner's group given by `Builder.tasks(level -> group)`.
- **Api** Declared toolkit menus (`lib.api.menu`, experimental, ADR-0016): `Menus.define` builds a `MenuDefinition`
  from a host's slot groups, fluid tanks, energy, progress and other values, a shift-click order, an `AccentTheme`
  and a `Layout` of rows and columns in GUI pixels; `register` adds its menu type, `open` opens it for a player. The
  layout is checked when defined (panel and title tab fit 320x240, nothing overlaps, every slot group placed once;
  dev runs throw), and text never moves slots. `ItemSlots.Builder.size()` is new.
- Lib binds a screen to every declared toolkit menu: the Accent panel in the definition's theme, slot frames, tank,
  energy and progress bars with their tooltips (tanks of any kind, unknown contents as "Unknown"), labels, values and
  status lines fitted into their boxes (drawn smaller at a large text size, never moving anything) and narrated, and
  bucket clicks on fluid tanks. Addons write no client code for it. **Api** `AccentToast.theme` draws a toast's title and news strip in a mod's theme.
  from a host's slot groups, tanks of any kind (fluid tanks take bucket clicks; unknown contents show as "Unknown"
  with their amount), energy, progress and other values, a shift-click order, an `AccentTheme` and a `Layout` of rows
  and columns in GUI pixels, with `Layout.value` for a live number in a text; `register` adds its menu type, `open`
  opens it for a player. The layout is checked when defined, or when registered for a definition built before Lib
  (panel and title tab fit 320x240, every slot group placed once and sharing no slot, status lines over `MenuStatus`
  enums; dev runs throw), gaps are never negative, and text never moves slots. `ItemSlots.Builder.size()` and
  `copy()` are new.
- **Api** Transfer port types (`lib.api.transfer` and `lib.neoforge.api.transfer`, experimental, ADR-0018): face
  modes (off, push, pull) packed per resource kind, allow and deny filters of keys and tags per port and kind, port
  settings saved by kind id (settings of a removed mod's kind are kept), the `TransferPort` handle and its builder
  (several buffers per kind, each with the modes it takes part in), the rule that between two active port faces
  only a pushing face facing a pulling face moves (the pusher does it), and `KindBridge`s from a kind to its
  capability (items and fluids built in). Ports do not move anything yet: `TransferPorts.Builder.build()` throws. New
  config `transfer.*` in both presets.
- **Api** Inventories (`lib.api.inventory`, experimental, ADR-0016): `ItemSlots` with per-slot roles (input, output,
  display), filters and limits, and `ResourceTank`/`FluidTank`, both journaled so transfers through their handlers
  roll back with the transaction; `lib.neoforge.api.inventory.Handlers` gives the NeoForge handlers for capabilities.
  Nothing saved is lost: stacks and tank contents of a removed mod are kept as unknown and saved back unchanged,
  stacks for slots a machine no longer has are kept as overflow, and a tank keeps a saved amount over its capacity.
  An item or fluid with a removed mod's component counts as unknown too, instead of loading without it.
  `ItemSlots.dropContents` drops the slots and overflow when a block breaks (unknown contents vanish with it).
- **Api** `Conduits.Builder.attachesToBlocks()` (experimental, for Farms FM1): the conduit's network logic gets
  `onNodeInvalidated` once whenever a block entity beside it appears, goes or is replaced, also when it arrives or
  leaves with its chunk, so addon conduits no longer need their attachable blocks to poke them. Other conduits are unchanged.
- **Api** Resource kinds (`lib.api.resource`, experimental, ADR-0017): `ResourceKind`, the `ResourceKinds` registry
  with built-in item, fluid and energy kinds, `KindKey` with save and network codecs (one for keys clients send), and
  `UnknownResource`, which keeps the saved contents of a kind whose mod was removed. Nothing uses them yet.
- **Api** Menu values (`lib.api.menu`, experimental, ADR-0016): a menu declares int, long, enum, energy, progress and
  tank values with server-side getters; Lib's toolkit menu sends the changed ones in one payload a tick at most, with
  longs and fluid components whole. `FluidKey.OPTIONAL_STREAM_CODEC`.
- **Api** Themes and bars for the Accent look (`lib.api.client.gui`, experimental): `AccentTheme` (in `lib.api.style`;
  Lib's cyan by default, so existing screens look the same; every Accent widget and drawing method takes one),
  `AccentTank` (the fluid's own sprite and tint through `FluidLook`), `AccentEnergyBar` (MU, with FE at the configured
  rate in the tooltip) and `AccentProgress` (arrow or flame) on the shared `AccentBar` type, with their numbers in the
  tooltip (hovered or keyboard-focused) and narration. The accent demo screen shows them.
- The shell look draws a conduit's contents inside the glass: the fluid's own textures, tint and light, a fill level
  on horizontal pieces and a full column on vertical ones, the flowing texture along the flow from the upstream side
  and a second lane flowing back. **Api** `ConduitLook.Shell` gains optional `inset` and `lane_width` fields;
  `ConduitQuad` gains `lightEmission` (existing constructors kept).

### Changed
- The Accent style's background is a bit darker (owner request): `Accent.GRAPHITE` 0xFF25292D to 0xFF1C2023, `BEVEL` 0xFF343A3F to 0xFF2C3135 and `SLOT` 0xFF15181B to 0xFF101215, so slots stay darker than the panel and the bevel still reads; TEXT and LABEL on the panel stay above 4.5:1.
- **Api** `Layout.Value`'s canonical constructor gained a fourth component, `@Nullable IntValue shownWhenNonZero`
  (null: always shown); code that built `new Layout.Value(value, key, width)` directly passes `null` or uses
  `Layout.value(...)`, and record patterns on `Layout.Value` take four components.
- **Api** `ConduitContents` holds a resource of any kind (`Optional<KindKey<?>> resource`) instead of a fluid; build
  fluid contents with `ConduitContents.ofFluid`, read them with `fluid()`. Fluid contents save as before; contents of
  other kinds save their kind and key, are not drawn yet, and load empty when their kind's mod is gone.
  `KindKey.STREAM_CODEC` is now `CLIENTBOUND_STREAM_CODEC`.
- **Api** Tank menu values and `AccentTank` take any resource kind: `MenuValues.Builder.resourceTank` (a `KindKey` of any
  kind) and `tank(kind, ...)` (one kind, by getters or over a Lib `ResourceTank`) next to the fluid `tank`;
  `MenuValueView.resource` reads any tank, `fluid` only fluid tanks. Unknown contents arrive as `UnknownResource` and
  the gauge shows them as "Unknown" with the saved amount. `AccentTank`'s new constructor takes kind keys and draws
  with the kind's `ResourceLook` (only the well for a kind without one); amounts show in the kind's unit.
  `MenuValueView.kind(TankValue)` gives the declared kind (null for any kind) so a screen can pick the empty unit;
  `ResourceTank.unknownAmount()` (default 0) lets the menu show the saved amount of any tank's unknown contents.
- **Api** Conduit contents of any resource kind are drawn, with the kind's client look: `ResourceLook` and
  `ResourceLooks` (`lib.api.client.resource`, client only, experimental) give a kind its sprites, tint, name and
  light; `FluidLook` is now the fluid kind's look (registered by Lib, `FluidLook.install` is gone). Packed contents
  hold a session look index instead of the fluid's registry id: `ConduitContents.packed()` and `packedFluidId` are
  replaced by Lib's own packing and `packedLookIndex`.

### Fixed
- Saved data written by a 1.21.1 world loads after the upgrade to 26.1: `LegacySavedData.computeIfAbsent` (`lib.save`,
  internal) reads `<namespace>_<path>.dat` from 1.21.1's data folder when the 26.1 file is missing, writes the new file
  and renames the old one to `.dat.migrated`.

## [0.15.0] - unreleased

### Added
- **Api** Conduit contents (`lib.api.conduit.ConduitContents`, experimental, for Farms FM1): a shared meaning for
  what a conduit shows inside it (fluid, fill step 0..4, upstream side, second lane), set with
  `ConduitHost.setContents` on the server and read with `ConduitView.contents()`. Saved and synced as `contents` only
  when not empty and only on change, the fluid by registry name; a fluid no longer registered loads as empty.
  `ConduitBodyKey.contents()` hands the client model the contents packed into an int (layout in
  `ConduitContents.pack`).
- **Api** `ConduitLook.Shell` (`"look": "shell"`, experimental): a translucent glass conduit whose border lines and rims
  Lib works out from the connections, with the border colour, border and rim widths as optional fields
  (`docs/api/conduit-addon.md`).
- **Api** `ConduitQuad` gains an optional `ConduitUv` (`lib.api.conduit.model`, experimental): the part of its sprite
  a quad shows and its quarter turns, baked like a block model face's `uv` and `rotation`; without one a quad shows its
  whole sprite as before.
- **Api** Custom conduit models (experimental, for Farms FM1): `Conduits.Builder.customModel(translucent)` marks a
  conduit whose client model comes from an addon's `ConduitModelHook`, registered in the client mod-bus event
  `RegisterConduitModelsEvent` (both in the NeoForge-side api jar, `lib.neoforge.api.client.conduit`). The hook names
  its sprites and supplies body and face quads per key (Lib's own by default); Lib caches the baked parts and still
  draws facades. A marked conduit without a hook, or a hook for an unmarked one, stops the client at startup.
  `ConduitQuad` gains a `sprite` (one of the hook's) and `ConduitQuad.ofSprite`.
- **Api** Addon conduits (`lib.api.conduit`, experimental, for Farms FM1): `Conduits.builder(modId, name, type)`
  registers a conduit type with Lib's conduit block and item (the shared `maxtech_lib:conduit` block entity, dyes and
  facades included), with a look, a creative tab, a wrench hook (`ConduitWrenchHook`) and a connection rule
  (`ConduitConnectionRule`) instead of a block subclass. `Conduits.host` gives the conduit in the world as a
  `ConduitHost` (a read-only `ConduitView` plus face, block-face and sync mutators); `blockOf`, `connectivity`,
  `isChunkPresent`, `place` and `useWrench` cover network logic, tests and an addon's own wrench. With a look, Lib
  supplies the conduit's block state file and item model definition from a built-in client pack (below the mods'
  own resources); a conduit block whose mod ships no loot table drops its own item.
- **Api** The pure conduit helpers are api (`lib.api.conduit`, experimental, for Farms FM1): `ConduitLook`,
  `ConduitShapes`, `ConduitConnections`, `ConduitFaceKey`, `ConduitColours` and `ConduitFaceModes` moved there from
  `lib.conduit` unchanged; `ConduitFaceModes.validateRegistered` stays Lib's (`@ApiStatus.Internal`).
- **Api** The network engine is api (`lib.api.network`, experimental, for Farms FM1): `Network`, `NetworkGraph`,
  `NetworkLogic`, `NetworkManager`, `NetworkType`, `NodeConnectivity` and `RouteTree` moved there from `lib.network`.
  `NetworkType.byId` returns an `Optional` (allocation-free) instead of null. Ticking, clearing and profiling stay Lib's
  (`@ApiStatus.Internal`); `lib.network.NetworkBootstrap` wires the config and the server lifecycle.
- **Api** `EnergyNetworks.feRate()`: the server's configured FE rate, for an addon's own FE edges (Farms FM1's
  sampler shows its MU to other mods' chargers as FE).
- **Api** Registration is api (`lib.api.registry`, experimental, for Farms FM1): `Registrars.create(modId, registry)`
  gives a `Registrar` whose entries are `RegistryEntry`s. Lib's internal `RegistryHelper.Registrar` and
  `RegistryEntry` now extend them, so existing callers are unchanged.
- **Api** Config files with presets are api (`lib.api.config`, experimental, for Farms FM1): `ConfigBuilder`,
  `ConfigFile` and `ConfigType` moved there from `lib.platform`; `PresetConfig` is an interface, made with
  `Configs.presetConfig(modId, anchor)` (Lib's class is now the internal `LibPresetConfig`); `Configs.builder` and
  `Configs.register` add plain client or common files.
- **Api** The task scheduler is api (`lib.api.schedule`, experimental, for Farms FM1): `ScheduledTask`, `TaskGroup`,
  `TaskPriority` and `TaskScheduler` moved there from `lib.schedule`, and `TaskSchedulers.newGroup(level)` gives an
  addon a group with Lib's configured budgets. `LevelTasks` stays internal and backs it.
- NeoForge's config screen (Mods, Config) for Lib's client and server files: every option and section has a name and
  a tooltip with its unit, range, default and, for `workers.threads`, that it applies after a world reload. Sections
  come in order of how often they are changed. `ConfigScreens` registers the same screen for an addon.
- `MenuHelper.craftingRemainders(player, recipe, input)` (Platform, not api): a crafting recipe's remainders worked
  out with the crafting player set, as vanilla's result slot does (NeoForge's `CommonHooks.setCraftingPlayer`).
- `ConfigBuilder.worldRestart()` and `gameRestart()` mark a value the game reads only at world load or startup.
  `ConfigHelper.builder(modId)` replaces `builder()`: values and sections get the translation key
  `<modid>.configuration.<path>`, and datagen writes their tooltips from the comments.
- `SyncedListIndex`: `$text` search words match a tooltip text from the new default method
  `EntryDescriber.tooltip`, built lazily with a per-rebuild budget; `setFilter` limits the view by a predicate.
- The Accent widget set for every MaxTech screen (`lib.client.gui.accent`, client only, not api): the Accent Frame
  look moved here from Storage, a text button (16 high, compact 12), icon buttons (plain, toggle, cycle), side tabs with
  flyouts, changed dots and badges, one scroll bar, an in-screen toast and a notice hook for outside screens. Dev runs
  show them with `/maxtech_lib accent_demo`.
- Accent pieces for screens that lay out their own lists and tables (`AccentPanel`, `AccentInset`, `AccentRow`,
  `AccentTabRow`, `AccentReadout`, `AccentTag`, `AccentStatus`), and `ScrollBar.draw` for a bar without a widget;
  `SidePanel` draws its scroll bar with it.
- **Api** Additive: `BlockInfoSink` gets structured entries as default methods that fall back to `line`: `status`
  (with a `Tone` and an optional sprite), `progress` (optionally with a sprite), `pips`, `stacks` (new record
  `InfoStack`) and `icon`. `BlockInfoRequest.Detail.BRIEF` is now a few short entries; the details go to `FULL`.
- Jade's compact view for every block with a `BlockInfoProvider`: a status dot next to the name, then one row of bars
  coloured by fill, item and fluid icons and mode icons; sneaking shows the details as text. Client options
  `overlay.detailLevel` (`compact` or `full`) and `overlay.sneakForDetails` (on).
- **Api** Conduit model geometry (`lib.api.conduit.model`, experimental, for Farms FM1): `ConduitQuad`,
  `ConduitTexture` and `ConduitBodyKey` move from `lib.client.conduit`, a quad gets a `ConduitLayer` (from its sprite
  as before, or forced translucent or cutout), and `ConduitParts` hands out Lib's own body and face quads.
- **Api** Conduit render value (experimental, for Farms FM1): `ConduitHost.setRenderValue(int)` sets an addon-defined
  value that `ConduitView.renderValue()` reads on both sides and `ConduitBodyKey.renderValue()` hands to the client
  model. Saved and synced as `render_value` only when non-zero and only on change; Lib's looks ignore it.

### Changed
- **Api** The Accent widget set is api (`lib.api.client.gui`, client only, experimental, ADR-0016): `Accent`,
  `AccentButton`, `IconButton`, `Icon`, `AccentPanel`, `AccentInset`, `AccentRow`, `AccentReadout`, `AccentTag`,
  `AccentStatus`, `AccentTabRow`, `AccentToast`, `ScrollBar`, `TextScale`, `TextFit` and `LayoutCheck` moved from
  `lib.client.gui`, `lib.client.gui.accent` and `lib.text` with the same names and drawing, so addons on the api jar
  draw the same look; `TextScale` gained an internal setter for the text size option, and `TextFit`, which is pure
  Java, lives in `lib.api.text`. Side tabs, `ScreenComponents` and the editor pieces stay internal.
- Config lang keys use the full path (`maxtech_lib.configuration.overlay.detailLevel`); the old last-segment keys are
  gone.
- The accessibility option is now called "Cable colour labels"; the word "conduit" no longer appears in player-facing text.
- Energy blocks show one entry in Jade's compact view (a stored-energy bar, or what they produce or use); the
  network's lines moved to the details.
- The task scheduler no longer allocates on ticks where a group's queue fills and drains, and a key registry interns
  with one hash probe and shrinks once after a large release instead of at every halving.

### Fixed
- A client with Lib but no mod that adds conduit blocks (Lib alone, or Lib with Farms) crashed at startup: the
  facade tint extension was registered with no blocks, which NeoForge refuses.

### Removed
- The device-casing GUI pieces (`lib.client.gui.casing`, client only, not api) and `/maxtech_lib gui_demo`: nothing
  uses them since the logic screens moved to the Accent look.

## [0.14.0] - unreleased (beta)

Ships with MaxTech Storage 0.9.0 (public beta). Report bugs on the issue tracker.

### Removed
- **Api** Breaking, Lib 0.13.0: Lib's guide is retired (MGM item 3); mods draw their guides with GuideME. Gone:
  `lib.guide` and `lib.client.guide` (guide screen, page parser, search, scenes, hold key, book item, live values,
  recipe sync, hot reload and the dev reload command), the Lib test guide, and `Guides`, `GuideElements`,
  `GuideColumns`, `GuideLiveValues` and `GuideScreens` from `lib.api.guide`. `GuideConfigValues` stays. The client
  config key `guide.hotReload` is removed.

### Added
- **Api** Experimental, Lib 0.12.0: energy diagnostics (MLE item 3). `EnergyNetwork.readout()` returns an
  `EnergyReadout` (supply, demand, delivered, brownout fraction, stored and capacity, time to full or empty, last pass
  cost) from fields the pass fills, without waking the network. Blocks show their endpoint through the new
  `EnergyNetworks.ENDPOINT_CAPABILITY` block capability; Jade and the scanner then add MU lines for them
  ("64 MU/t").
- **Api** Experimental, Lib 0.11.0: FE edges for MaxTech energy (MLE item 2). `EnergyEdge` puts another mod's block into
  an energy network as a producer and a consumer; Lib's `FeEdge` reaches it through a cached FE capability lookup and
  moves FE in transactions, counting only what moved. `FeEndpointHandler` exposes a MaxTech buffer as an FE handler.
  Conversion keeps exact units of the FE rate, so no round trip creates energy at any rate. New server config keys
  `energy.exportEnabled`, `energy.exportPerEdge`, `energy.exportPerNetwork` (0 = no limit) and
  `energy.edgePollTicks`; energy coming in is never limited. New: `FeRate.unitsOfFe`/`unitsOfMu`/`wholeFe`/`wholeMu`/
  `muCovering`, `EnergyEndpoint.exportLeft`/`countExport`, `EnergyNetwork.edgeExport`/`edgeCount`,
  `EnergyScheduler.edgeCount`/`activeEdgeCount`.
- **Api** Experimental, Lib 0.10.0: MaxTech energy core (`lib.api.energy`, MLE item 1): MaxTech Units (MU) with an
  FE rate in the server config (`energy.feRateFe`, `energy.feRateMu`, default 1:1, rounding never creates energy),
  producer, consumer and buffer endpoints, and energy networks with one pass per tick by priority, linear brownout,
  leftovers-only buffers, and sleep until something changes. Nothing uses it yet; Storage stays on FE.

### Changed
- `PresetConfig.presetProblems(Predicate)` also reports keys that must be in every built-in preset; Lib's `energy.*`
  keys are checked that way. Lib's energy system and its config keys are documented in `docs/context/energy.md`.
- **Api** Breaking, Lib 0.9.0: `ConduitType.createState()` and `CarriedItems.locate` / `CarriedItemSource.locate`
  return `Optional`; `ConduitType.placeholderColour()` is renamed `baseColour()`; `lib.api.guide` and
  `lib.api.carried` are experimental at package level and stay so after 1.0. Conduit types from other mods are not
  supported in 1.0.
- **Api** Javadoc on every public api type and member, checked by the build (`checkApiJavadoc` and doclint);
  `OwnerSecurity.setOpsBypassSource` is marked `@ApiStatus.Internal`. No signature changed. Inventory and open
  questions for 1.0 in `docs/api/lib-1.0.md`.

## [0.8.0] - 2026-10-15

### Added
- Guide scenes and step-by-step boxes for guide pages.
- Larger text option for MaxTech screens.
- Client option `accessibility.conduitColorLabels`: conduits show their dye letter and mode arrows or a diamond, and
  Jade names the colour and modes.
- Save format versions with migration steps and a versioned block entity base (`lib.save`), for save compatibility
  after 1.0.

## [0.7.0] - 2026-10-09

### Added
- Guide screens with markers and live network values.

## [0.6.0] - 2026-10-09

### Added
- Guide page elements: recipe layouts, `RecipeFor` and the guide layout tags.
- Guide search and a guided-progress start page.
- Guide pages open from items; guides hot reload.

### Fixed
- Guide recipe boxes are sized to their content.

## [0.5.0] - 2026-10-09

### Added
- Guide core: markdown pages and a device-book screen.

## [0.4.0] - 2026-10-08

### Added
- **Api:** carried gadgets are found through Lib, including in Curios slots.
- Device casing GUI pieces and a dev demo screen.
- Canvas widgets used by the logic node editor.

### Changed
- Tasks that idle together spread their backoff wake-ups.

## [0.3.0] - 2026-10-06

### Removed
- Leftover code from a shelved mod suite.

## [0.2.0] - 2026-10-06

Baseline: Lib imported into this repository (conduit networks, scheduler, content builder, widget toolkit, config
and presets).

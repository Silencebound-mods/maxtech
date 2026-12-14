# MaxTech Storage changelog

Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow semver (PRD §5.8).
Entries before 2026-10-06 are not recorded; 0.2.0 is the first version in this repository's history.
Api changes are marked **Api**.

## [Unreleased]

### Changed
- New textures for lumen and ember quartz, data and void crystal, the four dusts (lumen quartz, silicon kerf, tantalum, niobium) and the ore specks, drawn in vanilla's style instead of tinted vanilla sugar and quartz. Ingots and raw tantalite stay tinted vanilla textures.
- Redstone on ports, port parts, IO ports, interfaces and stock keeper rules runs on Lib's redstone control. Ports and IO ports in Pulse mode have an "Extra pulses" switch: Drop (the default) ignores a pulse while another waits, Queue keeps up to 64 and runs them one after another (a port waits for its rate between them); this replaces the fixed queue of 8. Interfaces and stock keeper rules have no Pulse. Saves and items from earlier versions keep their redstone mode; a queue of pulses was never saved, so none carries over.
- Redstone modes read "Ignore", "With signal", "Without signal" and "Pulse" on every device and stock keeper rule ("Ignore redstone" and "Ignores redstone" are now "Ignore"); the device label tab sends a label once you press Enter, pick a colour or close the tab, not on every keystroke. Needs Lib 0.60.
- Open terminals send their grid updates on different ticks instead of all on the same one, which evens out server tick time with many players at terminals; another player's or a machine's change can show up to 4 ticks later at the default `sync.listUpdatesPerSecond` of 4, your own takes and deposits show at once.
- Terminal grid counts (terminal, crafting, wireless, universal, encoding and board) are drawn in small text at the slot's bottom right, so neighbouring counts no longer run together; amounts from 1000 on read 1k, 1.2k, 45k, 1.2M (the tooltip keeps the exact count).
- The terminal's Recipe Book tab is gone, on wireless and universal terminals too: the Encoding Terminal writes recipes and its Recipe Book button opens the book (list, editor, recordings and sharing). Saved recipes are unchanged. The showcase has an Encoding Terminal station, and the JEI, REI and EMI stations use it.
- Guide: the links within the logic node reference page (pools, lists, step sequences, text format, rule inputs) open their section instead of showing "Page does not exist". The guide can be built as a website again (`runExportGuide`, `createGuideWebsite`).
- Guide tasks: the new Tasks page lists starter tasks (manual, controller, drive, cell, terminal) that tick off when you carry the item, shown by Lib's `<GuideTasks />` tag. Packs add or replace tasks as data files in `maxtech_storage/guide_tasks` (an item, tag or advancement goal; checked on load). Progress is saved per player.
- Blueprints can be shared as text: `/mtblueprint export` copies the held blueprint to the clipboard, `/mtblueprint import` loads the clipboard onto it (at most 30000 characters; blocks a blueprint may not hold are refused).
- The setup blueprint is now the blueprint (`maxtech_storage:blueprint`; old ones load as blueprints). It copies vanilla blocks too (containers empty; other mods' blocks only when a pack adds them to `#maxtech_storage:blueprint_allowed`, never `#maxtech_storage:blueprint_denied`) and names what it skipped; sneak-used on a cable it copies the whole network. Building a ghost takes plain items from your inventory first, then a carried wireless terminal's network (no terminal needed any more), and is free in creative. A blueprint holds up to 1024 blocks.
- The setup blueprint is now the blueprint (`maxtech_storage:blueprint`; old ones load as blueprints). It copies vanilla blocks too (containers empty; other mods' blocks only when a pack adds them to `#maxtech_storage:blueprint_allowed`, never `#maxtech_storage:blueprint_denied`) and names what it skipped; sneak-used on a cable it copies the whole network. Building a ghost takes plain items from your inventory first, then a carried wireless terminal's network (no terminal needed any more), and is free in creative. A blueprint holds up to 1024 blocks.
- Network goggles work held in a hand or in a Curios head slot as well as worn, and sneak-use switches their overlay between routes and a box on every device coloured by role (controller, storage, terminals, ports, other).
- The blueprint card is now the settings card (`maxtech_storage:settings_card`; old cards in saves become settings cards with what they hold). It also copies sensors, stock keepers and drive priorities. Config `tools.blueprint.rowLength` is now `tools.settingsCard.rowLength`.
- Logic sub-rules are shared per network: saving a rule whose sub-rule changed updates every rule on the network that uses it (where the player has logic access), a rule saved from an editor that did not change it keeps the network's version, and an imported, pasted or template rule keeps its own sub-rules under new ids when they clash. Exported rules carry their sub-rules; the server refuses damaged or oversized sub-rule data.
- Storage's logic actions (switch device, priorities, request and cancel craft, move items, send to pool, notify, write display, port filter, stock rules, set task) run as behaviours through Lib's logic api too; ids, settings, saved rules, access checks and simulate mode are unchanged. Another mod's logic actions run in the controller's rules after a run without error, never while a rule simulates, and only when the rule's owner has at least the logic level on the network (else the node says why); they show in the controller's action list like Storage's own. Actions reach only the controller's action service, nothing else of the controller.
- Sensors read other mods' sensor readings registered with Lib's logic api (needs Lib 0.45), such as Farms' gel vat progress: listed under the mod's name and named `reading.<mod>:<name>` in rules; a reading whose mod is gone reads 0. Logic script node types now come from Lib's KubeJS plugin (same `MaxtechLogicEvents` names; `notice` and `ruleRan` stay Storage's). A logic data file in both the `maxtech_storage` and `maxtech_lib` folders is logged once per game session, not on every reload.
- Storage's logic reads and events (item counts, sensors, devices, crafting status, crafting failures, item moves, terminals, stock keepers, machine pools, load shedding and tasks) run as behaviours registered through Lib's logic api (needs Lib 0.44); ids, settings, saved rules and memory are unchanged. Another mod's logic nodes now run in the controller's rules.
- The node editor's canvas and the controller's NODES diagram come from Lib (needs Lib 0.43); the editor looks and works as before.
- The logic rule engine now lives in Lib (needs Lib 0.42). Rule templates and sensor pack readers also load from the `maxtech_lib/logic_templates` and `maxtech_lib/readers` data folders; a file with the same id in the `maxtech_storage` folder wins, with a warning in the log. Saved rules load as before.
- The Logic Controller's rule buttons fold into an Add menu (paste, import, from card, templates) and a Share menu (copy, export, to card). The node editor's why line opens a panel listing every step, and a click selects that step's node; the settings panel is wider when the window has room. The remote's title tab says how old the notices shown out of range are, and the request wheel's empty slots show a "+" with a tooltip.
- The display settings are one view: source, presets, style, colour, window and interval are dropdowns that set the picked value (the preset grid and the source picker are gone, "</>" opens the text editor). The template editor has a "?" help panel, counts further problems and gives a wide display the preview under a shorter editor. The text editor has one toolbar row of colour, style and value menus, a taller box and recent icons. The material list says which names it did not understand; the task board's status line is green or amber by outcome.
- Device screens show numbers: the drive's totals line and gauge tooltips with 12 px transfer buttons, the storage block's percent and its five biggest kinds, the bulk drive's limit bar, the interface's Wanted/Held rows, fluid amounts in buckets with a fill bar and a work status line (working or why stuck), the cell workbench's full-width notice line with exact/fuzzy and allow/deny as dropdowns, the sensor's target block and side, the probe's time labels and sample tooltip, and the research list's lock rows and a scrolling detail.
- The showcase moved into Lib's showroom (`/maxtech showcase`, key K): Storage's 45 stations (those for Mekanism and other mods listed only while that mod is loaded), each on the same pad template with a checklist, items to give, two camera spots and a smoke test. The bridges and builders stations split into one per mod, and Ars Nouveau's Source, Thaumaturge's essentia and JEI, REI and EMI got stations. The old `/maxtech_storage showcase <station>` names open the same stations; the step walls and per-device labels are gone. `reset-steps` is gone, and `clear` now leaves the showroom.
- Choices that cycled on each click are dropdowns that list every option (Deliver and CPU in the craft request, the Recipe Book's filter and sort, the stock tab's field, CPU and redstone, the task editor's goal). The network log and the controller's alarms show each entry's age ("2m ago"). The network log, order list, sensor, security, task board and the recipe editor's worker list have scroll bars; list rows are 12 px (22 px for the Recipe Book's two-line rows), and the recipe editor fits the smallest window.
- Crafting and network screens: the crafting jobs screen shows every job as a chip and names what holds one up; the craft request is one screen with the amount over the plan (re-planned after a pause) and lists missing items first; the CPU view has a waiting line, a lanes and power line and a Tree/List switch; the controller's tabs are sized to their text with an alarm badge over a summary of status, warnings and power; the security module picks a level per row from a dropdown with a tooltip per level; the network log colours warnings and failures; history graphs name their time span.

### Added
- Encoding Terminal (block and cable part): the network's grid on top and a panel for writing a recipe straight into the network's Recipe Book (crafting, processing, smithing and stonecutting tabs, item and fluid substitutes, Save). Its slots only show what you click into them (fluids with a shift-click), your items stay where they are. JEI, REI and EMI fill the panel; the gear sets the worker, priority, amount and enabled state; the toolbar opens the Recipe Book. The grid shows as many rows as fit the screen. The recipe being written stays on the dropped block or part.
- FTB Quests (optional): task types `maxtech_storage:network_stock` (have N of an item or fluid in your team's networks, summed over all of them) and `maxtech_storage:research` (finish a research entry), and the reward `maxtech_storage:research` (grant a research entry to the claiming player's team). Progress follows network changes, at most once a second per team and resource, and member logins; nothing polls.
- KubeJS: `MaxtechStorageEvents` with `craftingJobStarted` (cancellable, before the job is queued), `craftingJobFinished`, `craftingJobCancelled`, `recipeBookChanged` (cancellable) and the startup event `registerRecipeMappings`, whose block to recipe type pairs merge with the `worker_recipe_types` datapack map. A refused job shows as refused; a refused book change as "cannot take this recipe".
- Recipe Book auto-detection reads Farmer's Delight's cooking pot (ingredients plus the bowl) and cutting board (all results, chance ones with their chance; the knife stays with whoever cuts) and Industrial Foregoing's dissolution chamber (items, fluid and both outputs).
- Recipe Book auto-detection reads PneumaticCraft's pressure chamber (through its interface), thermopneumatic processing plant, refinery and fluid mixer, Ender IO's alloy smelter (also smelting), SAG mill (chance outputs) and Slice'N'Splice, and Oritech's pulverizer, fragment forge, assembler, foundry, centrifuge, atomic forge, refinery and cooler, with fluids and byproducts.
- Recipe Book auto-detection reads Actually Additions' crushers (chance outputs), canola press and fermenting barrel, Immersive Engineering's multiblocks (crusher, metal press with its mold returned, arc furnace with slag, kiln, blast furnaces, coke oven with creosote, squeezer, fermenter, refinery, mixer, bottling machine, sawmill with sawdust) and Mystical Agriculture's seed reprocessor and essence furnace.
- Recipe Book auto-detection reads Modern Industrialization's steam, steel and electric single-block machines (chance outputs; inputs that are not used up come back; furnaces smelt).
- KubeJS: `MaxtechStorageEvents` with `craftingJobStarted` (cancellable, before the job is queued), `craftingJobFinished`, `craftingJobCancelled`, `recipeBookChanged` (cancellable) and the startup event `registerRecipeMappings`, whose block to recipe type pairs merge with the `worker_recipe_types` datapack map. A refused job shows as refused; a refused book change as "cannot take this recipe".
- Recipe Book auto-detection reads Farmer's Delight's cooking pot (ingredients plus the bowl) and cutting board (all results, chance ones with their chance; the knife stays with whoever cuts) and Industrial Foregoing's dissolution chamber (items, fluid and both outputs).
- Hologram logic events: Hologram clicked fires when a player with network access clicks a projector in the new Button style; Player near projector fires when the first player comes within the projector's Player near range (2 to 16 blocks, in its screen) and when the last one leaves, looked at on `logic.playerCheckTicks` only while a rule watches.
- Hologram logic actions: Show/Hide hologram, Set page, Set tone, Set text/value, Set highlighted item and Set chart values change what labelled projectors on the controller's own network show, at most `holograms.logicUpdatesPerSecond` (4) changes a second per panel. Projectors keep up to 8 pages of content, set up in the projector's screen.
- Hologram projectors (basic up to 3 x 3 blocks, advanced up to 8 x 8): a floating, see-through teal panel above the block showing anything a display shows, set up in the projector's screen (size, offset, distance, rotation, tilt, colour, scanlines, face the player), or shown as a spinning item render with its value or a 3D bar chart (Style). A click on a lit panel opens what it shows (a terminal searching for the item, a CPU view) or works on a list row, with the network's access rules. Same-facing projectors side by side or stacked merge into one screen. They need the Holographic Displays research and draw network energy (`holograms.energyPerProjector`, 10 MU/s, plus `holograms.energyPerPanelBlock`, 4 MU/s per block of panel); a network that cannot pay puts the panel out (needs Lib 0.47).
- Hologram projectors (basic up to 3 x 3 blocks, advanced up to 8 x 8): a floating, see-through teal panel above the block showing anything a display shows, set up in the projector's screen (size, offset, distance, rotation, tilt, colour, scanlines, face the player), or shown as a spinning item render with its value or a 3D bar chart (Style). Same-facing projectors side by side or stacked merge into one screen. They need the Holographic Displays research and draw network energy (`holograms.energyPerProjector`, 10 MU/s, plus `holograms.energyPerPanelBlock`, 4 MU/s per block of panel); a network that cannot pay puts the panel out (needs Lib 0.47).
- Hologram projectors (basic up to 3 x 3 blocks, advanced up to 8 x 8): a floating, see-through teal panel above the block showing anything a display shows, set up in the projector's screen (size, offset, distance, rotation, tilt, colour, scanlines, face the player). Same-facing projectors side by side or stacked merge into one screen. They need the Holographic Displays research and draw network energy (`holograms.energyPerProjector`, 10 MU/s, plus `holograms.energyPerPanelBlock`, 4 MU/s per block of panel); a network that cannot pay puts the panel out (needs Lib 0.47).
- A craft request for an item the Recipe Book has no recipe for lists the recipes your machines could use (alt-right-click an entry, "Craft: find a recipe"), preferred machines first. When a preferred machine's recipe is clearly the one, Start adds it and starts the craft without a pick; a toast offers Undo, which cancels the job and takes the recipe out again.
- The Recipe Book lists one row per output by default, with a strip of machine icons, one per way to make it, preferred machines first; identical recipes from several mods are one row naming every mod. A switch shows all machines the game knows instead of only yours, a row's tooltip lists its inputs and outputs, "?" lists the search tags, and Preferred orders the machines per category.
- Recipe Book search takes tags like JEI's: `@mod` (a mod or a machine), `#tag`, `>item` (an output) and `<item` (an input), and the long forms `machine:`, `out:` and `in:`; double quotes keep spaces in one term. The Recipe Book keeps preferred machines per category (smelting prefers the blast furnace over the furnace by default), saved with the book.
- The Recipe Book lists one row per output by default, with a strip of machine icons, one per way to make it, preferred machines first; identical recipes from several mods are one row naming every mod. A switch shows all machines the game knows instead of only yours, a row's tooltip lists its inputs and outputs, "?" lists the search tags, and Preferred orders the machines per category.
- Recipe Book search takes tags like JEI's: `@mod` (a mod or a machine), `#tag`, `>item` (an output) and `<item` (an input), and the long forms `machine:`, `out:` and `in:`; double quotes keep spaces in one term. The Recipe Book keeps preferred machines per category (smelting prefers the blast furnace over the furnace by default), saved with the book.
- Recipe Book search takes tags like JEI's: `@mod` (a mod or a machine), `#tag`, `>item` (an output) and `<item` (an input), and the long forms `machine:`, `out:` and `in:`; double quotes keep spaces in one term. The Recipe Book keeps preferred machines per category (smelting prefers the blast furnace over the furnace by default), saved with the book.
- Debugging in the node editor: Pause stops a rule (no actions; everyone in the editor sees it), Step runs it once and marks the nodes that ran, and a strip next to the tools replays the last runs (`logic.debugReplayRuns`, default 10). Runs are kept only while the editor is open; closing the last editor resumes the rule.
- Sticky notes and wire bends in the node editor: the note tool adds a note (up to 256 characters, 32 per rule), and a double-click on a wire adds a point to route it around nodes. Both save and export with the rule and change nothing it does; rules saved before load unchanged.
- New logic nodes: Item arrives or leaves (the first of an item comes into the network, or the last goes), Alarm raised or cleared (the network controller's alarms) and Alert (a sound and a toast for the owner's team near the controller and a team chat line, at most once per cooldown, default 30 s, never below `logic.alertMinCooldownSeconds`, 5 s). Notify, Write to display and Alert take a text wire that replaces their message.
- New logic nodes: Band (on below one value, off above another), Text format (a text from a template with `{name}` and `{name:short}` placeholders), Make a list, Top of a list, Filter a list, List statistics and Check a list. Lists and texts are new wire types; a list holds at most `logic.listMaxItems` entries (64).
- Sharing recipes: select boxes on manual and recorded recipes in the Recipe Book tab (plus one that selects every such recipe the search and filter show), and a screen on the Recipe Library core with the book's size, its memory and a Share row. "Copy selected" writes the selected recipes (up to 2,048) for a Recipe Data item, replacing what it held; the recipes stay in the world's save (the item carries only an id and a summary), which keeps the recipes of up to `crafting.recipeLibrary.recipeDataEntries` (64) items and drops the one used longest ago past that; "Import" adds an item's recipes to another library with their switches and priorities, skips those the book holds already, stops at a full book and says how many came in.
- Record once: Record in an interface's mode tab, or a Recipe Recorder used on the interface, notes the items and fluids that go into and come out of the machine it faces while you craft once by hand. The recording ends once the machine is still with outputs, on Stop, or after `crafting.recordTimeoutSeconds` (300); it opens in a terminal's Recipe Book tab for the interface's group or machine and goes into the book only when you save it, as recorded unless you changed its ingredients or outputs (then as manual). One recording per player; logging out or breaking the interface cancels it.
- Recipe Book tab in the terminal's crafting group: one list of the book's recipes and the detected ones, with search, filters (all, enabled, detected), sort (name, worker, priority), a worker filter, switches and priorities (-999 to 999); a banner names a missing, conflicting or full library. The recipe editor (New, or a click on a recipe) has crafting, processing (up to 81 inputs and 6 outputs), smithing and stonecutting modes, item and fluid substitute switches, a pin or open tag per slot, chances on outputs, a worker pick list of the network's workers and groups or a typed label, and Save and Delete. Slots are set from the inventory, the network list, the cursor or a JEI/REI drag; JEI's or REI's "+" on the terminal fills an open editor. Detected recipes are read only, with Copy to manual.
- Essentia cells with Thaumaturge: an essentia controller chip (with amber) makes a cell that holds essentia of any aspect, 1 byte per `cells.essentiaPerByte` essentia; storage blocks take essentia too, and ports, storage buses and terminals handle it like chemicals. Buses reach jars through their top and never store into a void jar or a jar holding another aspect. Without Thaumaturge the cells keep their essentia until it is back.
- Source cells with Ars Nouveau: a Source controller chip (with a Source gem) makes a cell that holds Source, 1 byte per `cells.sourcePerByte` Source; storage blocks take Source too, and ports, storage buses and terminals handle it like chemicals. Without Ars the cells keep their Source until it is back.
- Source counts in hundreds for energy, batches and port rates: `network.energy.sourcePerUnit` (100) Source cost and count like one item.
- Recipe Library: a core with library shelves around it in any shape (connected textures) holds the network's Recipe Book. Each shelf takes four recipe memories in four tiers (32, 128, 512 and 2,048 recipes, `crafting.recipeLibrary.tier<N>Recipes`); the book holds what the memory adds up to. Taking memory out of a full book is refused; a broken shelf keeps every recipe, and the book takes no new ones until memory is added again. One library per network: a second core shows that the network already has one. The book stays with the core's item when it is broken. Recipes get into the book with the terminal's Recipe Book tab, which follows.
- Interfaces work machines for the Recipe Book: an interface part works the block it faces, an interface block every machine beside it, and each counts as a worker for that block (vanilla furnaces also for their recipe type) and for its label as the group. A book recipe's crafts go to the idle workers first, then the least busy; stuck ones are skipped (`crafting.dispatchStrategy` now applies to pattern providers only). The interface's mode tab sets a blocking mode: off, wait until empty, full sets only, or until the result is back.
- Recipe Book auto-detect: the recipes of the machines interfaces face (furnaces, smoker, blast furnace, campfires, brewing stand, Storage's machines; stonecutter and smithing table for the Crafter; Mekanism and Create processing machines when installed) are listed greyed and enabled one by one. A line that cannot run says why; an enabled recipe a datapack removed stays, marked missing. Packs map more blocks to recipe types in `data/<namespace>/maxtech_storage/worker_recipe_types/`. The list shows in the terminal's Recipe Book tab, which follows.
- Network canister in three tiers (16, 64 and 256 buckets per slot, `tools.canister.tier<N>Buckets`): a handheld tank for fluids and every other stored kind but items. It fills from and empties into its bound network wirelessly, into and out of tanks and machines it is used on, and picks up and places fluids like a bucket. A canister slot upgrade doubles its slots up to four; sneak and scroll picks the active slot.
- Network builder's wand: bound to a network, it builds lines, walls, floors and boxes between two clicked corners, extends a clicked surface by one layer and replaces the blocks in an area (the old blocks go into the network), all with blocks from the network and through the normal placement and break checks, with an outline preview. Use in the air undoes the last action. At most `tools.wand.maxBlocks` blocks per use.
- Alt-right-click on a stored terminal entry opens a small menu: pin or unpin it, or locate it (the L key and shift-right-click still work). Other features add their own rows to it.
- Locating an entry in a terminal now opens a result panel over the grid (one row per drive cell, chest or other storage device in a loaded chunk, with its amount; click a row to outline only that block) instead of chat lines, and draws a line from you to each outlined block while the outline shows.
- Crafting CPU co-processors in three tiers (basic, advanced, elite) that join a CPU cluster and add 1, 4 or 16 lanes past the tier's lane cap, up to 64 per CPU (`crafting.cpu.coProcessor.*`). Advanced and elite ones count once researched; each active lane costs the tier's MU per lane.
- Crafting CPUs display source: one line per CPU with the item it makes, a bar, crafts done of total and the time left (idle CPUs read idle), or the steps running now across the CPUs; the style button switches between the two.
- Request wheel: a key (V by default) opens a ring of eight pinned items; one click pulls a stack from the network of the carried pocket uplink, shift one item, ctrl as many as fit. Pins are set in the wheel (drag from the inventory or from JEI) and kept per player and network.
- The terminal entry menu has "Add to request wheel": it pins the item in the wheel's first free slot.
- Universal wireless terminal: crafted from a wireless terminal, a crafting tablet and a pocket uplink, it keeps their link, charge and settings in one item (parts bound to different networks do not craft). Use opens the terminal; the rail switches to the crafting grid and the uplink, and carried in the inventory or a Curios charm slot it does the uplink's overflow and magnet work. The separate items stay.
- Separate insert and extract priorities for drives, bulk drives, storage blocks, subnet controllers and storage buses: unlink them in the priority tab to fill one store first but empty another first. Extracts now take from the highest extract priority first. Existing devices keep their priority as both, linked.
- Processing patterns take up to 81 inputs (`crafting.patternMaxInputs`, 1 to 256): the pattern terminal shows 16 at a time in a scrolling 4 by 4 grid, recipe viewers fill all of them, and a pattern tooltip lists the first nine and counts the rest. Patterns above a lowered cap keep working; the terminal only refuses to encode new ones.
- Provider pulls of non-item kinds now count in the network's transferred statistics, as port moves do.
- Right-clicking a crafting CPU core opens a progress view of its job: the crafting tree or a compact step list, each step with done/total, crafts in flight and what it waits for (a provider's reason, a missing input, power), the time so far and an approximate time left, and Cancel with the crafting terminal's rule. An idle CPU shows its size. Jobs now save when a CPU took them; jobs saved before show the elapsed time as unknown.
- Pickup magnet on the pocket uplink: with it on, items you pick up go to the linked network first (what it cannot take, because it is full, out of range or offline, goes to your inventory as usual). Using the uplink now opens a screen with the overflow and magnet switches and an allow or deny list of up to 9 items that both follow (an empty list still takes every item; old filters carry over as allow lists); the right-click gestures are retired. A key, unbound by default and under "MaxTech Storage gadgets", toggles the magnet while the uplink is in the inventory or a Curios slot.
- The CC: Tweaked peripheral lists, counts, checks and requests crafts of every stored kind: `kind` takes `item`, `fluid` or another kind's id (`maxtech_lib:mekanism_chemical`), rows name chemicals by their own id, and a name only a chemical has needs no kind. Display templates and layout scripts take a chemical's id wherever they take an item's: `{icon mekanism:hydrogen}`, the script's `icon` widget and `grid`/`table` entries draw it with its icon and name, and `{count mekanism:hydrogen}` now parses. Logic's craft nodes ask for and follow crafts of chemicals.
- Port, storage bus, cell and view filters name every stored resource kind: a filled tank of another kind (with Mekanism, a chemical tank) names what it holds, as a filled bucket names its fluid, and JEI and EMI drag chemicals onto filter and pattern slots. Tag and mod entries work per kind (`#mekanism:gaseous`), and export ports export exactly the chemicals their filter names.
- Autocrafting with every resource kind the network stores: processing patterns take chemicals as inputs and outputs (shift-click a pattern slot with a filled chemical tank, or pick the chemical from the terminal's grid), the planner and the terminal's craft requests include them, and pattern providers put them into a machine and pull them out through the kind's bridge. A machine without transactions (Mekanism's) gets a batch's chemicals last and only if it promises to take all of them; one that takes less than it promised and keeps it gets the batch as it is, and the rest goes into the network, so nothing is made or lost.
- Displays, smart labels and logic count every resource kind the network stores: a right click on a display's item slot with a filled bucket or chemical tank counts what it holds (tag counts too, in the kind's unit, with its icon), a smart label used with a filled chemical tank counts the chemical, template counts take a chemical's id (`{count mekanism:hydrogen}`), and logic's item and fluid pickers, compare rules and moves through ports take chemicals.
- Terminals list every resource kind the network stores, not only items and fluids: with Mekanism, chemicals show with their icon, colour and amount, a new kinds tab on the terminal's side (a checklist of every stored kind, any mix, remembered per terminal type; the old items/fluids/all button setting carries over) and search (`@mod`, `#tag`, names) find them, a Mekanism chemical tank on the cursor fills from a chemical entry and a right click empties it back, and Locate finds them. The universal cell (storage blocks) holds every stored kind, chemicals at `cells.chemicalMbPerByte`, never a radioactive one.
- Ports and storage buses move every resource kind another mod bridges, not only items and fluids: with Mekanism, import ports take chemicals from tanks and machines, the block's side last so only what really moved counts. A storage bus moves a tank's chemicals at once and credits only what moved; a rolled-back move goes back through a side of the block that allows it (a Mekanism tank's front only gives, its other sides only take), and what does not go back is kept, saved with the port and settled with the network. A storage bus refuses a store into (or a take from) a block before moving anything when no side of it can undo that, reading a Mekanism block's side configuration to know that up front (a block without one is checked by simulation, and one holding none of the chemical or full of it waits until a side was found once), and leaves a block alone whose handler can only execute. Export ports and filters for chemicals come with the terminals.
- Chemical cells with Mekanism (10.7.19 or later): the Chemical Controller Chip makes a cell for gases, infusion types, pigments and slurries (`cells.chemicalMbPerByte`; no radioactive chemicals); a world without Mekanism keeps their chemicals until it is back.
- Display sources "Crafting blockers" (only the stuck steps of one crafting job, each with its reason and missing amount) and "Crafting steps" (one row per step with crafts done of total and its state), following the job for the item picked in the setup or else the newest running job, and the layout script widgets `blockers` and `steps`.
- Display layout script, the advanced mode of "Edit as text": lines place widgets (big number, progress, light, gauge, ring, sparkline, icon, grid, table, stacked bar, ETA, histogram, ticker, bar, text) in `row:` and `columns` blocks, with the template editor's placeholders, limits, autocomplete and live preview.
- Network Stock Link (with Create 6.0.10 or later): a Create packager against it reads the network as one inventory, so Stock Keepers and Stock Tickers list the network's items, orders leave it as packages and arriving packages unpack into it.
- EMI recipe pages for the lithograph, fabricator and assembler (and for Lib-based machines such as the Farms mixer), with the machines as workstations.
- EMI (1.1.24 or later) compat: the fill button on the terminals, the pattern terminal and the crafting tablet, and ingredient drags onto filter and pattern slots; the terminal's stored amounts count for EMI's craftable markers.
- A storage bus never mounts a backpack (block tag `maxtech_storage:bus_blacklist`, Sophisticated Backpacks listed; packs can add blocks).
- Curios compat on 1.21.1 again: the restock belt, wireless terminal, crafting tablet, logic remote, pocket uplink and portable cell work from Curios' belt and charm slots (Curios 9.6.1 or later).
- Network bridges reach AE2 (19.2.20 or later) and Refined Storage (2.0.9 or later) networks on 1.21.1 again.
- Controllers are a CC: Tweaked peripheral on 1.21.1 again (CC: Tweaked 1.122.0), behind the `computercraft.enabled` switch.
- KubeJS (2101.7.2 or later) compat is back on 1.21.1: machine recipe schemas and the `MaxtechLogicEvents` group.
- Building Gadgets 2 and Construction Wands Revived (4.2.2 or later) take building blocks from the network of a bound pocket uplink carried in the inventory or a Curios slot, within its wireless reach and paid from the network's energy. No other mod takes from the network through the uplink.
- Display copier pick mode: sneak-use in the air, click a display, then a drive, energy cell, chest, tank or machine, and the display shows it (a chest, tank or machine up to `display.pickRange` blocks away). `DisplaySettings` gains an optional `target` position (saved as `target`, sent in the settings packet).
- Display panels: a new panel placed against a chest, tank, energy store or machine starts showing that block: a chest its items as the icon grid, a machine what it does (running, idle, no energy), a tank or energy store its fill or charge in percent ("Block behind"); against anything else it keeps the power default. The settings still override it.
- Display copier: sneak-use on a display copies its settings, use on a display pastes them on its whole wall (every screen of it); panels you may not configure keep theirs.
- Display panels: a new panel placed against a chest, tank, energy store or machine starts showing that block (how full it is, its charge, whether it works) as the new "Block behind" source; against anything else it keeps the power default. The settings still override it.
- Content previews: with Shift, a storage cell's tooltip shows a grid of its twelve biggest kinds with their amounts and "+N more"; a bulk drive item and a storage chest item show what they hold the same way. A cell writes this summary (new item component `maxtech_storage:cell_contents`, keys without their components) whenever it writes its stats; an unreadable summary reads as none.
- Comparison: holding a storage cell or energy cell (on the cursor, or in the main hand) over another shows the difference in capacity, green or red, and a "Compared with held" line.
- Tooltips of storage cells, drives, energy cells and the wireless terminal use Lib's tooltip builder: bars for bytes and energy, icons, coloured state lines and the Accent frame. A cell's parts (memory modules, add-ons, filter) show while Shift is held; the words are unchanged.
- Display panels: big number with a trend arrow, progress, status light, gauge, ring and sparkline faces, with a target
  amount and light thresholds in the settings screen. Old saves load unchanged.
- Display panels: item icon grid and table (new Top items source), stacked bar by kind (new Storage by kind source),
  time left, hourly bars and a scrolling ticker. Old saves load unchanged.
- Display panels: a new panel opens on ten presets, the source button opens a grouped picker, the settings show only the
  controls the source uses and a live preview draws the face.
- Display panels: "Edit as text" turns a display into a custom one written as a template with placeholders (counts,
  rates, top items, bytes, power, time left, jobs, alarms) and colour tags, with an error line and a live preview;
  "Back to preset" undoes it. Old saves load unchanged.
- Custom displays: bar, status light and item icon widgets inside the template text, autocomplete for names, items and
  tags in the editor, and the server's reason on the error line when it refuses a save. A rate read again after nobody
  saw the display shows a dash until it has a new span instead of a rate over the gap.
- REI: entries can be dragged onto the pattern terminal's draft slots, the request board's request slot, port filter
  slots and the view filter, as with JEI.
- Guide: 3D scenes on eleven pages (getting started, cables, drives, terminals, ports, pattern providers, crafting
  CPU, IO port, interface, logic controller, energy), with short labels on the blocks.
- Crafting toasts: the player who started a job gets a toast when it finishes, stops (items missing, a changed
  recipe), is held up by a locked provider (once per job) or someone else cancels it; inside the terminal a click
  opens the job.
  Client option `crafting.toasts`; server option `crafting.teamToasts` (default off) sends them to the team too.
  The terminal's jobs tab shows a red badge for a stopped or held job and amber for one waiting for a CPU or power;
  device side tabs show amber when the network has no power, and the generator provider's tab shows why it is stuck.
- Terminal sizes: a button next to the sort buttons picks small, tall or fill (as many rows as the window holds),
  saved per terminal kind; the screen is never taller than the window. Replaces the `terminal.tallLayout` option.
- View filter: an item set up in hand with up to nine items, fluids or tags (exact or fuzzy, show or hide); up to four
  in a terminal's filter slots limit what its grid shows. Terminal, crafting and pattern terminals (block and part)
  have the slots, which keep the filters and drop them when broken.
- View filter slots on the wireless terminal and portable cell (kept in the item) and on the storage chest (kept in
  the chest and in its item when broken). A portable cell holding filters keeps its chip in the workbench.
- Pattern provider and crafter lock modes (Mode & redstone tab): locked with or without a redstone signal, one batch
  per redstone pulse, or one batch until its result returns. A job uses another provider meanwhile or waits and names
  the lock; Jade shows a holding lock, and the mode drops with the block and copies with the blueprint card.
- Placer drop mode: the placer (block and part) can drop a stack or a single item of its filtered item in front of
  it instead of placing blocks, set in the mode tab next to pulse or continuous. It pauses while
  `world.placer.dropEntityCap` item entities (default 16) lie there.
- NeoForge's config screen (Mods, Config) for Storage's client, common and server files: all 310 options and their
  sections have names and tooltips with units, range and default, the most often changed sections come first, and
  the `[modules]` switches and the animated effects say they apply after a game restart.
- Terminal search: `$text` matches the tooltip (built only while such a word is searched, then cached). A button next
  to the search shows all entries, only items or only fluids; the choice is saved with the pins and tabs.
- Pattern terminal: x2 and ÷2 buttons (shift: 8) scale every amount of a processing pattern; ÷ is greyed out with
  the reason while an amount would not stay whole. Stonecutting and smithing tabs (and JEI's + for those recipes)
  write patterns the crafting assembler runs like crafting patterns.
- Crafting terminal (block and cable part): the terminal screen with a 3 x 3 crafting grid fed from the network.
  Taking the result refills the grid from the network, shift-click crafts up to 64 times, leftovers such as empty
  buckets go to the network, and JEI's or REI's "+" fills the grid, with a request button for missing ingredients.
  The grid keeps its items and drops them when the terminal is broken.
- Crafter: holds nine crafting, stonecutting or smithing patterns and crafts them itself when a job needs them, no
  pattern provider or assembler needed (`crafting.crafterEnergyPerCraft` MU per craft). It drops with its patterns
  and any results still inside.
- The crafter and the crafting assembler show the item they craft, turning behind their glass while they work (client
  options `visuals.craftingDisplay` and `visuals.craftingDisplayDistance`).
- Pattern terminal and request board show the network's items. The pattern terminal is now the terminal screen with
  the pattern panel under a shorter item grid (it fits a 240 high window without scrolling): select a draft slot and
  click an item, or drag one onto a slot from the grid or JEI, to set it without taking anything. The request board
  posts a request for an item clicked in its grid or dragged from JEI, and shows how many the network holds of each
  request. Placed terminals and boards keep working.
- Ports: right-click a filter slot to make it fuzzy (any damage or components), a tag of its item or its whole mod,
  for import, export and the storage bus; JEI items and fluids can be dragged onto the filter. Export ports keep a set
  amount in the target per slot (regulator) and can take their filter's kinds in turn (round robin). New option
  `ports.filter.exportKeysPerOperation`.

- Crafter speed cards: the ports' speed card goes into a Crafter's upgrades tab (`crafting.crafterSpeedCards.slots`, 4), and each multiplies its crafts at once by `crafting.crafterSpeedCards.multiplier` (2). The cards drop with the Crafter.

### Removed
- Pattern providers, pattern items and the pattern terminal are removed; worlds keep no migration. The terminal's pattern overview and crafter manager are gone with them: the Recipe Book tab lists the recipes and their priorities. `crafting.dispatchStrategy`, `crafting.providerExtraSlots` and `crafting.patternMaxInputs` are gone.
- The crafting assembler, and the Crafter's pattern slots: crafting-table, stonecutter and smithing recipes run on Crafters from the Recipe Book. Pattern providers run processing patterns only; a crafting pattern in a provider is ignored and a new one is refused. Placed assemblers are gone from worlds with whatever their buffers held, and patterns in a Crafter placed before are deleted; nothing was released with them. `crafting.assemblerEnergyPerCraft` is gone.
- The status crown and light strip (owner decision 2026-10-18). A placed one turns into air when its chunk loads, and
  a controller that still lists one as a module drops it.

### Changed
- Storage screens take Lib's new flat look and follow its GUI theme (dark, light, high contrast) and motion setting, warnings and status colours included.
- Every Storage GUI icon (the terminal rail, tabs and view buttons, the Jade overlay icons) is redrawn in the minimal line style: 1 px strokes in one colour, tinted with the GUI theme.
- Machine export adds the machine's detected recipe to the Recipe Book of the networks it touches, instead of writing a pattern.
- The crafting card is made from a basic memory processor instead of a blank pattern.
- A job whose workers are all busy waits for one.
- The Crafter is a Recipe Book worker: it crafts the book's crafting-table, stonecutter and smithing recipes, `crafting.crafterCraftsAtOnce` crafts at once (1 by default), so more Crafters craft more in parallel. Its label is its group. It needs the Interface research, its screen shows its status and label, and it drops with the results it still holds.
- An interface working machines, and a Crafter, drop their workers when the Interface research is revoked; a result hold read from a save counts in its network as soon as the interface joins it.
- A Recipe Book batch lost with its machine (broken mid-batch, a Crafter too, or nothing came back in time) is sent to the group again; the job takes its inputs from storage again and waits while they are short. A machine that loses three batches in a row is stuck with "machine lost" until another machine takes its place, and a step with no worker left waits instead of ending the job.
- The crafting CPU view and the crafting CPUs display show how a Recipe Book step's workers are doing ("2 of 5 busy"); the view lists the stuck ones with their place and reason on hover, and the display turns the step amber with the reason while only stuck workers are left. Worker status is pushed when it changes, never polled.
- Generator providers also run the Recipe Book's generator recipes (no inputs) for the block they face or their label.
- **Api** (0.15.0): `WorkerType.Crafter` gains an optional group label; a recipe with one runs only on Crafters with that label. `WorkerType.crafter()` and `new WorkerType.Crafter()` stay any Crafter, and recipes saved without a label load as before.
- Screens, tooltips, config and the guide count distinct stored items, fluids and chemicals as "types" instead of "kinds" ("12 types", "Storage by type", "Bytes per type"); the terminal's Kinds panel is now Types. Config keys and saved data are unchanged.
- **Api** Storage's api follows Lib 0.36.0's rename (`KindKey` is `StoredKey`, `ResourceKind` is `ResourceType`) (Storage 0.14.0).
- Research runs on Lib's research engine. Progress is shared per Lib team (the FTB Teams party, else the player alone); vanilla scoreboard teams no longer share research. Saved progress from earlier versions is imported the first time a world loads: each member brings their old team's nodes, points, tokens and scans to their team, and request and task boards follow the team. The old files stay as they were. Data packs, the tree's JSON and KubeJS edits are unchanged.
- Crafting CPU clusters run on Lib's multiblocks: inner corners of a CPU wall are framed now, and the growth preview also shows a cluster's lines while a core is held (no growth cells, since a second core would conflict). Worlds load as before. A right click on any part of a formed cluster opens its core's progress view; with a block in hand it places the block.
- The storage controller runs on Lib's multiblocks: inner corners of a controller wall are framed now, and a controller whose primary sits in an unloaded chunk waits for it instead of acting on its own. Controller blocks beyond `controller.size.max` belong to no controller (they used to become controllers of their own). A block placed from a named item next to a controller hands its alarm rules to it. Worlds load as before; a controller saved without a placed time counts as the newest, so it wins no merge, and one saved without a size cap keeps every block active until it reads its research. While a controller's primary sits in an unloaded chunk, a controller placed next to one of its loaded blocks takes that block; when the primary loads, the two merge and the older one stays primary. Controller saves of this version cannot be loaded by older versions (their multiblock is lost there).
- **Api** (0.13.0): `Recipe` gains `picked`, the exact key the player placed in each input slot. With a substitute switch off a slot takes only that key; on, a recipe taken from a game recipe also lets in what that recipe's ingredient allows (its tag); exact inputs and recipes without a source recipe stay exact. The constructor now refuses a picked key or a slot override of another kind than its input (a fluid pin on an item slot). Recipes saved before have no picked keys and do not load; nothing was released with them.
- **Api** (0.12.0): `storage.api.crafting` gains `Recipe` (one Recipe Book entry: inputs and outputs, mode, worker type, priority, enabled, source, recipe-wide substitutes and per-slot overrides), `WorkerType` (Crafter, machine or generator, by recipe type, block or group label) and `Worker`, which replaces `PatternProvider`. `PatternProvider` is removed from the api; nothing outside Storage implemented it.
- The cable layer is now Lib's Cable Layer (`maxtech_lib:conduit_layer`, with new path and route modes, a preview, undo and pick-up); old cable layers load as it with their cable, colour and charge. Bound to a controller it takes cables from that network and stores dug blocks there; unbound it uses the inventory. It costs `tools.layer.energyPerCable` MU per cable and the new `tools.layer.energyPerDug` per dug or covered block, and refuses a run its charge does not cover instead of laying part of it. Its recipe is Lib's (iron, a piston, string and redstone). `tools.layer.maxLength` is now Lib's `conduitLayer.maxLength`.
- Crafting jobs put finished outputs into network storage as each batch arrives instead of holding them in the CPU until the job ends; the CPU keeps only what later steps of the job need. A craft delivered to you arrives batch by batch while you are in range; what does not fit stays in storage.
- A filled tank of another kind (a Mekanism chemical tank) clicked onto a filter slot now names what it holds (the chemical) instead of the tank item; an empty tank still names the item.
- **Api** (0.11.0): `StorageContents` takes Lib `KindKey`s: `amount(KindKey)`, `keyId(KindKey)` and `kindKey(int)` (empty for an id not in use). `amount(StackKey)`, `keyId(StackKey)` and `key(int)` stay as deprecated methods.
- **Api** (0.10.0): `storage.api.crafting` keys are Lib `KindKey`s: `PatternIngredient.matches(KindKey)`, `PatternIngredient.Exact(KindKey)`, `PatternOutput(KindKey, ...)` and the new `PatternProvider.pushKinds(..., Object2LongMap<KindKey<?>>)`, which the network calls. The `StackKey` constructors, `matches(StackKey)` and `push(..., Object2LongMap<StackKey>)` stay as deprecated overloads; a provider that overrides only `push` still gets items and fluids through the default `pushKinds`. A pattern never holds energy or an unknown resource. Encoded patterns and pattern provider saves from earlier versions load unchanged.
- Storage cells are saved in 16 files (`data/maxtech_storage_cells_<n>.dat`, each with its own backup) instead of one, so a damaged file takes only its cells out of use and a save writes only the files whose cells changed. A world's single `maxtech_storage_cells.dat` is split when the world first loads (all 16 files are written before the game goes on) and kept as `.migrated`; if neither it nor its backup can be read, its cells stay out of use until a readable copy is put back, and new cells get ids above theirs.
- Dev showcase: pads are 15 x 15 instead of 9 x 9, each station shows one idea (23 stations, up from 12: terminals,
  chests, P2P, display, world devices, hubs, controllers, antennas, CPU clusters, stock keeper and crafting card are
  new) and every part has a small display label naming what it does. `showcase` builds all stations in rows of five.
- Needs MaxTech Lib 0.15 (the Accent widgets moved to Lib's api); screens look and work as before.
- GuideME is no longer bundled in Storage's jar: Lib 0.15 bundles it and draws Storage's guide, with the same pages,
  tags, scenes and website. A `<Config>` key may now name another MaxTech mod's value (`maxtech_lib:energy.feRate`).
- The logic controller, logic remote and logic admin screens use the Accent Frame look like every other Storage
  screen; the controller's label, status and power priority moved to the device side tabs.
- With the same pattern in several providers or crafters, the highest pattern priority gets its batches first and
  what it does not take goes to the next lower priority; equal priorities share as before. Before, priority only chose
  between different patterns.
- The crafting assembler has glass windows now. It and the crafter no longer occlude: light passes through them
  (dimmed by one level, like leaves), and neighbouring blocks draw the faces that touch them. They still conduct
  redstone and still suffocate. A provider or crafter keeps pulling results left in an assembler's or crafter's
  buffer (the network had no room) until it is empty, instead of waiting for the next batch; while nothing moves it
  retries less often, up to every 100 ticks.
- Screens use Lib's shared Accent widgets: one button set for every button, one scroll bar, tooltips through
  vanilla widget tooltips. Buttons that were drawn by hand in the generator, provider, sensor, security, board,
  controller (tabs and craft limits) and puzzle screens are now real widgets, so they take keyboard focus and
  narration. The world device's mode button and the pattern terminal's encode arrow are icon buttons.
- Jade shows storage blocks in two rows: the name with a status dot in the front line's colours, then bars and icons
  (a drive's fill bar and largest items, the controller's channel and energy bars, a cable's or hub's channel bar, a
  port's mode arrow and rate with its filter items). Sneak for the full details; the scanner and analyzer print the
  same in words.

### Fixed
- Condition switches, cable condition switches, P2P links and controller alarms no longer load a chunk again while it unloads (which could hang a dedicated server on stop), and status lights (controller, modules, energy cells) no longer load the chunk next to theirs.
- A dedicated server could hang forever while stopping: a power source unloading beside its controller's chunk loaded that chunk again to switch the controller off.
- A crafting job whose origin block ended up cut off from its network (a broken cable or device between them) now moves to the part with its CPU, else the part with the controller, instead of stalling for good; with neither, it pauses until the network is joined again.
- A job saved while pattern providers ran it, with a step that has no Recipe Book recipe, now ends cancelled and returns its CPU's buffer instead of waiting forever.
- A job step whose inputs storage no longer has (after a lost batch) shows "missing inputs" in the job view.
- The Recipe Book also refuses amounts its save cannot hold; a detected recipe whose new body it cannot save after a datapack change is marked missing instead of keeping the old body.
- A Crafter moved with its data by a mover that ignores its push block forgets the batches it was saved with, so they are not counted twice.
- A recipe with more than 6 outputs no longer crashes the world save: the Recipe Book refuses it, detected recipes with more outputs are listed greyed with the reason, machine export says so, and recordings and recipe viewer transfers keep the first 6 and tell you. A save entry that cannot be written is left out with a log line instead of failing the save.
- A crafting CPU's progress view no longer shows or cancels a job from a linked network the viewer may not access.
- The pattern terminal's crafting, stonecutting and smithing modes no longer fill input slots they do not show.
- A pattern provider waiting for a chemical from a machine that only executes no longer shows "output blocked" while the
  output is not there yet. A batch a machine took only part of now shows its own stuck reason instead of waiting
  silently.
- A cancelled crafting job no longer voids fluids storage has no room for: the CPU keeps them and stays busy until
  storage has room; breaking the core puts them in the controller's recovery bin.
- Cable part items (terminals, ports, display panel, interfaces, links and the rest) are centred in their icons, with
  the front turned towards you.
- Storage's saved data (cells, crafting jobs, networks, mail, research and the rest) from a world played on 1.21.1
  loads after the upgrade to 26.1 instead of starting empty.
- Guide scenes no longer crash when no server config is loaded (the guide's web export, a client outside a world):
  server config values read as their defaults until the file loads.
- An item or fluid of a removed mod no longer makes a whole storage cell unreadable. The unknown entry is kept as
  saved, still takes its bytes and kind, and comes back when the mod does; everything else in the cell stays usable.
  The cell's tooltip and the cell workbench show how many unknown entries it keeps. Bulk drives, bridge held stores,
  recovery rows, crafting jobs and runs, pattern provider batches, mail inboxes and cell filters keep such entries the
  same way (a kept filter entry matches nothing, so an allow list stays restrictive); stock keeper rules drop just the
  unknown key, and a cell whose memory module was removed loses only that module.
- Encoded patterns, bulk drive items and interface items naming an item or fluid of a removed mod are no longer lost
  from inventories and containers: the unknown part is kept as saved and comes back with the mod. Such a pattern is
  shown as unusable and never crafts; a placed drive or interface keeps the part and takes nothing in its place.
- A placed interface whose stock holds an item or fluid of a removed mod no longer loses all its stock slots or tanks:
  only that slot or tank is kept as saved (empty, taking nothing in), goes onto the item when the interface is broken
  and comes back with the mod.

## [0.9.0] - unreleased (beta)

Public beta. The mod is feature-complete and waits for feedback from servers, modpacks and other mods. Report bugs and
requests on the issue tracker. Worlds from the beta will load in 1.0: any change to the save format ships with a
migration. Keep backups anyway.

### Added
- Sensors read MaxTech energy network values (`mu.supply`, `mu.demand`, `mu.received`, `mu.supplied`, `mu.stored`,
  `mu.capacity`, `mu.ticks_to_full`, `mu.ticks_to_empty`, `mu.pass_nanos`) from blocks that show a MaxTech energy
  endpoint; the signal probe and the analyzer show the energy network's readout, also on a fuel generator that feeds
  a network.
- Network bridge block with AE2 and Refined Storage adapters, so a MaxTech network can share items and fluids with
  those networks.
- Showcase stations for channels, bridges and priority, and an energy station: a network run by a fuel generator
  alone, with energy cells of every tier and a chest holding a signal probe and a network analyzer.
- Device mode is a side button on device screens.
- Glass storage cables with one glowing lane.
- Block entities, cable parts, saved data and storage cells save a data version, so later updates can migrate old
  worlds.
- Controller upgrade cards: batch amplifier, efficiency core and surge regulator cards go in the controller's new Cards
  tab, 4 slots plus 1 per further controller block, at most 12 (`controller.cards.*`), behind the new Upgrade Cards
  research node. The Network tab lists the installed cards.
- Every controller records its telemetry history, keeps a ledger and runs up to 4 redstone alarm rules
  (`controller.recorders.*`); its blocks give a redstone signal while a rule holds. The History tab and a network
  terminal's new Network history tab show graphs, ledger and rules, each behind its own research node (Network
  Telemetry and the new Network Ledger; Network Tuning for the rules).

### Changed
- Energy cells, fuel generators, the creative energy source, display panels, network anchors, security modules,
  research terminals, sensors, condition switches (blocks and parts) and crafting CPUs use no channel and count towards
  no device limit: they join whenever cables connect them, also on a network whose channels are full, so other devices
  may get the channels they held. Their fronts show only online or offline.
- The `pack` preset now lists every energy key (`controller.inputPerTick`, `network.subnet.inputPerTick`,
  `network.energy.fluidMbPerUnit`, `cells.portable.energyCapacity`, `cells.portable.maxInput`), with the same values
  as before.
- Needs MaxTech Lib 0.13 (Lib's guide is retired). The guide's screen previews, live network values, comparison-table
  columns and `<LogicGraph>` element, which only Lib's guide drew, are removed.
- GuideME (26.1.15-beta or a later 26.1 version) draws Storage's guide and is a required dependency, bundled inside
  Storage's jar. The Storage manual and GuideME's hold key (G over an item's tooltip) open it; Lib's guide no longer
  shows Storage's pages.
- Storage runs on MaxTech energy (MU) instead of FE (MLE item 4). Each storage network is a MaxTech energy network:
  fuel generators touching it feed it, its controller's buffer charges first and energy cells take what is left, and
  operations still pay per operation from them. Other mods' FE blocks next to an energy cell join it through edges;
  fuel generators are network devices with one channel each; P2P energy links carry MU; sensors' `energy.*` values are
  MU; every Storage block and carried item takes FE at Lib's rate (`energy.feRateFe`/`feRateMu`, 1:1 by default) and gives
  FE out only under Lib's export settings. Saved FE becomes MU once (block entity data version 8; the fraction of one
  MU an uneven rate leaves is kept); carried items convert when first read. Config keys `network.adHoc.bufferFe`,
  `controller.bufferFe`, `network.subnet.bufferFe`, `services.mail.fePerStack` and `crafting.cpu.tierN.fePerLane` are
  now `...Mu`/`mu...`; the old keys are read for one more version and log a warning. **Api**: `StorageNetwork`'s
  `storedEnergy()` and `energyCapacity()` are in MU (no signature change).
- Fuel generators already placed now take a channel each and join as the newest device when they load, so on a
  network already at its channel limit they stay offline (and feed nothing) until a channel frees up or a hub adds
  capacity. Machine and subnet controller items from before show their energy as MU.
- Requires Lib 0.12 (`[0.12,0.13)`).
- The storage controller is a multiblock: controller blocks placed face to face in any shape form one controller.
  Every face touching a cable or device is a root link, each block adds 10,000 FE buffer and 1,000 FE/t input, and
  research raises the size from 8 blocks to 16, 32 and 64 (`controller.size.*`). Touching controllers merge;
  breaking the block that holds the state hands it to another block.
- No device limit any more: channels limit networks (`controller.maxDevices` removed).
- Batch amplifier, efficiency core and surge regulator blocks no longer join the controller and have no recipe; a
  controller's fill turns them into cards (block entity data version 3), and broken they drop their card.
- Telemetry recorder, ledger module and alarm module blocks do nothing any more and have no recipe; a controller's
  fill moves an old ledger module's rows into its ledger and an old alarm module's settings into a rule, once (block
  entity data version 4). Network snapshots keep the controller's alarm rules (snapshot format 4).
- Security module, network anchor, antenna mount, wireless access mount and dimension bridge are network devices
  placed anywhere on the network, each using one channel. Several security modules all turn on the controller's rules;
  wireless range counts from each wireless access mount and antenna; an anchor keeps the chunks up to itself; a paired
  antenna mount links the antenna's site into the network. Old worlds keep the blocks in place as devices with their
  settings (block entity data version 5).
- The controller capacitor bank is gone: its +40,000 FE and +1,000 FE/t went into the tier-1 energy cell (now
  140,000 FE and 2,000 FE per transfer; `controller.modules.capacitorBank.*` removed). A placed bank in an old world
  becomes a tier-1 energy cell in place, bank items become energy cells, and the controller moves the FE above its
  capacity into those cells once (block entity data version 6); nothing it does not fit is lost. An existing server
  config keeps its old tier-1 values (100,000 FE, 1,000 FE): config files are not rewritten, so set
  `energy.cells.tier1.capacity` and `maxTransfer` by hand to get the new defaults.
- Status crowns and light strips are decoration placed anywhere on the network (on a cable or touching a device) and
  use no channel; they show the state of the network's controller and change only when it does. Lights attached to a
  controller in an old world keep working in place (block entity data version 7). English names drop "Controller".
- Channel arrays, capacitor banks and device buses no longer join the controller. Old controller saves migrate (block
  entity data version 2) and keep their FE, name, settings, alarms and recovery rows.
- Research for the multiblock controller: the three Controller Cluster nodes are Controller Size I to III (tiers 2, 3
  and 4, asking for a busier network each), Upgrade Cards moved to tier 2, Network Telemetry needs only the logic mask,
  Network Tuning is called Redstone Alarms and follows Network Telemetry, Efficient Power follows Upgrade Cards, and
  Network Oversight no longer needs a larger controller. Teams that completed a Controller Cluster node have the
  Controller Size node of the same step; the old ids stay in saved research. A team with Efficient Power but not
  Upgrade Cards gets Efficient Power back as a skip token.
- Server config keys moved: `controller.modules.batchAmplifier.*`, `efficiencyCore.*` and `surgeRegulator.*` to
  `controller.cards.*`; `controller.modules.telemetryRecorder.*` and `services.ledger.*` to
  `controller.recorders.telemetrySampleTicks`, `telemetrySamples`, `telemetryMaxKeys`, `ledgerDays` and
  `ledgerMaxRows`; `controller.modules.networkAnchor.*` and `controller.modules.dimensionBridge.*` to `devices.*`. The
  old keys are read for one more version: a value other than -1 still applies and logs a warning naming the new key;
  values left at the preset default move by themselves.
- Channel array and device bus have no recipe or creative tab entry any more; Jade calls every retired expansion block
  retired and says what to do with it.
- Jade shows a controller network's root links in use, a wireless access mount's range, an anchor's chunks, a security
  module's rules and what a status light shows.
- Holding a controller block shows where it would join the nearest controller (the cluster preview no longer waits for
  an expansion block).
- Guide: the controller page covers the multiblock, cards, recorders and older worlds; the network devices and status
  lights have a page of their own.
- The core showcase station builds a two-block controller with upgrade cards.
- **Api** Breaking, Storage 0.5.0: `StorageContents.latestSnapshot()` returns `Optional`; `StorageNetwork.Status`
  lost the unreported `CONTROLLER_CONFLICT` and `TOO_MANY_DEVICES`; `storage.api.crafting` is experimental. Storage
  now requires exactly Lib 0.9.x.
- **Api** Javadoc on every public api type and member, checked by the build. No signature changed. Inventory and
  open questions for 1.0 in `docs/api/storage-1.0.md`.
- Priority uses the full integer range.
- A broken bridge keeps refused fluid in its item.
- Faster bridge pending totals.

### Fixed
- Showcase redstone examples that never fired.
- Showcase P2P is fed through its front.
- Refined Storage export list stays bounded; bridges work across merged networks.

### Removed
- The retired priority add-on, router and buffer.

## [0.4.0] - 2026-10-15

### Added
- Channel hubs in three tiers.
- A second controller goes on standby.
- Channel wording in the probe, alarms, analyzer and logic.

### Changed
- **Api:** `StorageDevice.bandwidthDemand()` is renamed `operationsPerSecond()`.

## [0.3.0] - 2026-10-14

### Added
- Channels replace bandwidth as the network limit.
- Crafting: bandwidth reserve for crafting pulls, energy per operation, job inputs in runs, 16,000 mB fluid batches.
- Crafting: craft limits, delivery of finished crafts to the requester or a label, provider shown in the job view,
  order lists (`mtlist1`), pattern overview tab with per-pattern priorities, generator providers that craft by
  switching a machine on, missing-item failure with remote toasts and reach.
- Logic module: rule core with compiler and incremental evaluator, controller, node editor, cards with in-game
  copy/paste and datapack templates, text export/import, timer, day/night, math, statistics, hook, for-each, step
  sequence, machine pool, parameter and cross-network nodes, action budgets, simulate mode, pinned values, change
  history, logic remote, KubeJS script nodes and events, FTB Teams budgets and notices, admin overview.
- Sensor block and part that read a neighbouring block; fluid, energy, free space, craft status, tag and redstone
  strength reads; pack readers.
- Device labels with a network index and shared label tab; copy a device's settings to all devices with its label;
  smart labels showing a count, fill or machine state.
- Displays: rich text, history charts, sparklines, task board, production stats, alarm panel, build material list with
  take-all, store and take items by clicking, framed display walls.
- Terminal: locate an entry's drives and cells, export the inventory list, scroll the pattern terminal on short
  windows, own side tab icons.
- Empty a cell into the network or fill it from the drive; recovery bin for voided and lost items.
- Setup blueprints with ghost paste and auto-build; ghost preview for clusters.
- Colour-blind palettes and status glyphs; wrench shows cable connection modes; advancement tree matching the guide.
- Network settings snapshots for admins; network profiler command; REI support next to JEI.
- Wireless terminal picks a block from the network; one key opens carried gadgets; logic remote reaches its network
  from anywhere.
- Bundled redstone channels; pause low-priority devices when network power runs low; push mode for the creative
  energy source; FTB Teams party network caps; land claim check for devices using a faced block.
- Storage manual in Lib's guide (GuideME dropped); drive screen and shared priority tab; AE2-style crafting request,
  status and pattern terminal screens.

### Changed
- Cables have equal width with tier bands and tier lanes; no cable animation; the connector ring is gone from cable
  ends.
- Light grey textures and facing looks for devices.
- Every screen's text and panels fit the smallest GUI.

### Fixed
- Catalysts are returned to jobs and late byproducts stored.
- Condition switches wake only when research can change them.
- Logic controller tabs and list rows are clickable; the editor's top bar fits any window size.
- Showcase export port, subnet stub and crafted-output theft.

## [0.2.0] - 2026-10-06

Baseline: Storage imported into this repository (cells, drives, terminals, cables, crafting, controller, wireless
terminal, config and presets).

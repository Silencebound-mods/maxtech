# MaxTech Farms changelog

Format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow semver (PRD §5.8).
Api changes are marked **Api**.

## [Unreleased]

### Changed
- The gel vat is now a multiblock of gel vat cage blocks (`maxtech_farms:vat_cage`, four from glass and iron nuggets; placeholder recipe and textures): touching cage blocks form one vat with one specimen. It runs only when the cage is exactly the box its mob needs, the sampled hitbox rounded up (chicken 1x1x1, creeper 1x1x2, enderman 1x1x3, spider 2x2x1, a baby zombie 1x1x1); otherwise it idles with a need line ("Enderman needs 1x1x3"). Packs set a mob's size with entity type tags `maxtech_farms:vat_size/<w>x<w>x<h>`. `vat.maxSize` (5) caps each side; a bigger mob needs the new shrink card (placeholder recipe) and is shrunk evenly (a dragon to 5x5x3). The screen opens from any cage block, a lab tube joins any of them, the bottom ring lights in the vat's state colour and gel fills the box. Breaking blocks keeps the contents in what is left; the specimen and cards drop when the last block breaks, and that block keeps the vat's filter and rate, which a new vat placed from it takes back (a block placed into a standing vat keeps that vat's settings). When two vats merge, the absorbed vat's specimen and cards move into the survivor if it holds none, and drop otherwise. The old `gel_vat` block is gone, with no migration. Specimens now record the sampled mob's size, so specimens of different sizes no longer stack.
- The gel vat's upgrade cards and slots run on Lib's upgrade api (`lib.api.upgrade`); numbers, stacking, caps, item ids and saves are unchanged. The cards' tooltips are now built with Lib's tooltip builder, with the same text.

### Added
- Running vats earn research: each successful cycle gives the vat owner's team `research.pointsPerCycle` (1) points per danger class level, once per cycle however many kills its batch has, and the team's first successful cycle of each mob adds `research.firstCultureBonus` (45, about an hour of one class I vat). Cycles and different mobs cultured count towards the Mobs tab's row milestones, which complete by themselves once both targets are reached (scaled by `research.costMultiplier`), in tree and milestones mode. Vats without an owner and research off earn nothing; points give no skip tokens. Milestone targets are placeholders.
- A formed gel vat shows its specimen's mob standing still inside the gel (a baby or a slime of the sampled size; shrunk with a shrunk vat). Looking at any of its cage blocks opens a mint hologram panel beside the vat, on the side facing you: mob, danger class and generation, Growth, Gain and Strength as bars, success chance, cycle time, kills per hour and the cycle's progress, or the vat's status when it does not run.
- Research for Farms, on Lib's research engine: the tree `maxtech_farms:research` (data pack entries under `data/<namespace>/maxtech_farms/research/`), progress per team. The Mobs tab is a grid of four columns (Speed, Output, Containment, Sampling) and three rows; each cell needs the cell above it and its row's milestone (`mobs/milestone_2`, `mobs/milestone_3`), and the first row is open from the start. A gel vat belongs to the player who placed it: a specimen of danger class III, IV or V pauses the vat ("Needs research") until the owner's team has the class, and a speed III to V, batch or player-kill upgrade the team has not researched counts nothing (the screen says how many). Vats placed before this have no owner and need research off or placing again. `research.mode`: `tree` (default), `milestones` (only the rows gate; every cell of an open row is free) or `off`; `research.costMultiplier` (1.0) scales costs. Until the experiment bench, points and the research screen exist, entries are completed with `/maxtech research grant`. Not researched means it simply does not apply, nothing pauses: a vat set to Boost or Auto runs Normal until its team has the rate (the screen says so, and the switch refuses the rate), a vat's kills store no experience without the experience store, and a sampler acts as if it held the highest range and scan speed tier its holder's team has researched (asked when a sample starts). The showcase command makes the player who runs it the owner of the vats it builds. Cell contents and costs are placeholders.
- Gel vat cycle progress as a logic sensor reading (`maxtech_farms:vat_progress`, through Lib's logic api): 0 to 100 % of the current cycle, 0 without a specimen the lab rolls. With MaxTech Storage installed, a sensor facing a vat lists it and rules read it (`reading.maxtech_farms:vat_progress`); a sensor sees progress only as often as it polls. Farms still runs without Storage.
- Server limits, all off by default (`limits.*`): most vats per lab (`maxVatsPerLab`, 0 = off; the newest vats show "Lab full" and do not roll), a cycle floor (`minCycleSeconds`, 0 = off), a global yield multiplier on kills (`yieldMultiplier`, 1.0; the cost stays the same), experience from vat kills (`xpDrops`, off; the mob's vanilla amount per kill) stored in the lab hub up to `xpCapacity` (1395, levels 0 to 30) and taken by sneaking and using the hub with an empty hand, and a switch for the player-kill upgrades (`playerKillDrops`, on). A config reload wakes the labs. Vats now save their owner and placement time. Vials per craft are config too (`sampler.vialsPerCraft`, 4); the vial recipes have their own type `maxtech_farms:vial`.
- Gel vat drop tiers. Common drops roll as if a player killed the mob, so drops behind a player kill (blaze rods, spider eyes, a zombie's rare iron) now come too, without looting or XP. Drops in the item tag `maxtech_farms:player_kill_drops` (skulls and heads) come only with the new player-kill upgrade, each at 2 % per kill (`upgrades.playerKillPercent`), replacing their own chance; cards add up to at most 10 %. Drops that need something about the killer (a creeper's discs, a frog's froglights) never drop yet. Mobs with an empty or missing loot table get their code-added drops through a virtual kill (`drops.virtualKills`: `off`, `empty_tables` (default) or `every_roll`, which is slow and fires death and drop events to other mods). The upgrade is crafted from bones, gold ingots and an emerald; placeholder recipe and texture.
- Gel vat upgrades for its four upgrade slots: speed I to V (cycles at 150 / 250 / 500 / 1000 / 2000 %, so class I's 20 s cycle goes down to 1 s; `upgrades.speedPercentTier1..5`) and batch I to IV (2 / 4 / 8 / 16 kills per cycle, each paid like one kill, rolled in the same pass; `upgrades.batchKillsTier1..4`). Upgrades of one kind stack (each speed upgrade adds its percent above 100, so two speed II run at 400 %; batch kills add up, two batch II roll 8, at most 1024); a speed upgrade put in mid-cycle starts the shorter cycle at once. Crafted from four copper / iron / gold / diamond / netherite around a slime ball (tier I) or the tier below, with redstone dust (speed) or lapis (batch) in the corners; placeholder recipes and textures. Specimen values now apply: Growth shortens the cycle to 55 % at 10 (`traits.growthPercentAt10`), Strength lowers nutrient and MU to 64 % at 10 (`traits.strengthPercentAt10`), linear from 100 % at 1.
- Gel vat rates, switched on its screen: Normal, Boost (twice as fast for 2.5 times the nutrient per cycle, the same MU; `rates.boostSpeedPercent`, `rates.boostNutrientPercent`) and Auto (boosts above 60 % hub tank fill, normal below 40 %, keeps its rate in between; `rates.autoBoostAbovePercent`, `rates.autoNormalBelowPercent`). Each cycle pays the rate it started at. Packs can lock every vat to one rate and hide the switch with `rates.lockedMode` (`off`, `normal`, `boost`, `auto`).
- The gel vat has a screen: a specimen slot, four upgrade slots (empty until speed and batch upgrades exist), a drop filter (8 items and 4 tags, allow or deny, from Lib's filter editor) and a status with the danger class, success chance, cycle time and cost per cycle. Drops the filter does not pass are discarded and the cycle costs the same. An empty hand opens the screen (sneak to take the specimen out); the vat drops with its slots and filter. Vats saved by earlier builds keep their specimen.
- Vials (`maxtech_farms:vial`): the sampler now uses up one vial per sample, taken from the player's inventory, and refuses with "no vial" without one (the screen shows NO VIAL; a failed or cancelled sample keeps its vial). Four vials from a glass bottle and an iron or gold nugget. The sampler's screen also shows the charge and the vials left. Saved data is unchanged.
- Sampler upgrades: three range tiers (+50 / +100 / +200 % interaction range) and three scan speed tiers (x1.5 / x2 / x3, a shorter hold), set by crafting the sampler with an upgrade item (`sampler_range_upgrade_1..3`, `sampler_speed_upgrade_1..3`, each four copper / iron / diamond around an ender pearl or redstone dust; placeholder recipes). Only a higher tier than the sampler has applies; charge and the other upgrade are kept. Tiers are the data components `sampler_range_tier` and `sampler_speed_tier`; numbers in config (`sampler.rangeBonusTier1..3`, `sampler.scanSpeedTier1..3`).
- Enriched and advanced nutrient media (`enriched_medium`, `advanced_medium`, with buckets, in `maxtech_farms:nutrient_media`), made in the mixer from 1000 mB water and one additive of their dimension: magma cream or nether wart (Nether) for enriched, chorus fruit (End) for advanced. Each tier has its own mixer numbers in config (`mixer.enriched*`, `mixer.advanced*`; defaults 200 / 400 ticks at 20 / 40 MU per tick). The lab hub's tank holds one medium at a time and reports its tier (`HubStorage#mediumTier`); canisters carry any medium. Colours are placeholder tints.
- Danger classes I to V for mobs, from health + 2 x attack + 3 x armour of the mob type's default attributes, cut at
  `danger.classIIScore` to `classVScore` (40, 100, 200, 400); entity type tags `maxtech_farms:danger_class/i` to `/v`
  override it. Specimen tooltips show the class. Each class has its own cycle (`rolls.cycleTicksI` to `V`: 400, 500,
  600, 800, 1000 ticks) and cost (`rolls.costPercentI` to `V`: 100 to 400 % of the per-roll nutrient and MU; class
  II-V numbers are placeholders). The medium in the hub's tank caps the class a lab cultures (`danger.basicMaxClass`
  II, `enrichedMaxClass` IV, `advancedMaxClass` V); without a medium nothing runs.
- Cycles succeed with a chance: `success.curve` (generation=percent table, default `1=25, 5=50, 10=75`) for class I,
  shifted down for higher classes (`success.startII` to `V`: 20, 15, 10, 5 %), at most `success.maxPercent` (90). A
  failed cycle pays and drops nothing. Each vat keeps its own cycle; `rolls.cycleTicks` is gone.
- Gel vat (`maxtech_farms:gel_vat`, FM1's minimal specimen block): holds one mob specimen (click to put one in,
  sneak with an empty hand to take it out, empty hand shows its state), drops with it. Beside a lab tube it joins the
  lab: every `rolls.cycleTicks` (400) the lab rolls all its specimens' mob loot tables in one pass into the hub's
  output, for `rolls.nutrientPerRoll` (100 mB) and `rolls.muPerRoll` (200 MU) per specimen from the hub (placeholder
  numbers). A lab short of either rolls what it can pay; a full output pauses it until something is taken out.
- The sampler's screen shows scan information while it targets a mob: the target (name, health, distance), live readouts while sampling (generation, then Growth, Gain and Strength as they are found), the finished sample, and why a mob can't be sampled (out of range, no charge, players and bosses). The glass stays clear otherwise. Client option `sampler.screenOverlay` turns it off.
- Mixer numbers in config (`mixer.boneMealPerRun`, `waterPerRun`, `mediumPerRun`, `durationTicks`, `muPerTick`, defaults in both presets): the recipe says what is mixed, the config how much, how long and at what MU cost. Recipe viewers show the configured numbers (the defaults until the server's config reaches the client).
- Basic nutrient medium (`maxtech_farms:basic_medium`): a pale green fluid with source, flowing, liquid block and
  bucket, in the fluid tag `maxtech_farms:nutrient_media`. The lab hub's tank now takes only nutrient media (water and
  lava no longer go in; a lava bucket used on the hub goes to the fuel slot).
- Mixer (`maxtech_farms:mixer`): 1000 mB water and one bone meal make 1000 mB basic medium in 5 seconds for 10 MU per
  tick (the `maxtech_farms:mixer` recipe, so amounts, time and MU are recipe data a datapack changes; tank size
  `mixer.tankCapacity`). A lab tube beside it powers it from the lab hub. Water goes in and medium comes out through
  pipes and buckets; a click on its screen's medium tank fills a canister or bucket. It drops with its contents.
- Canisters (`canister_small`, `canister_medium`, `canister_large`): hold 1,000 / 4,000 / 16,000 mB of medium
  (`canister.smallMb`, `mediumMb`, `largeMb`), fill and empty like buckets in any amount; empty ones stack to 16,
  filled ones to 1. Recipes: four iron ingots, gold ingots or diamonds around a glass pane.
- Lab tubes are 8 px wide (were 6 px); their bars stay 1 px.
- Lab tubes have smoky grey glass (was clear cyan) and a near-black stripe on the glass beside their bars.
- The lab tube item looks like a piece of tube in the world (was a flat glass pane).
- The sampler is a thin graphite tablet with a glass pane and a screen in hand, on the ground and in frames; the
  inventory keeps a flat icon.
- The mod itself: an empty `maxtech_farms` on Lib's api.
- Server config `maxtech_farms-server.toml` with presets (`standalone`, `pack`); values arrive with the features that
  read them. The `presets_complete` GameTest checks that the presets and the values match.
- Specimen item (`maxtech_farms:specimen`): what was sampled, generation, Growth, Gain, Strength and up to two traits;
  identical specimens stack to 16.
- Sampler (`maxtech_farms:sampler`): hold use on a mob for 2 seconds (a bar under the crosshair fills) to take a
  fresh specimen; a refused sample lets the mob's own interaction happen. Runs on MU
  (`sampler.muPerSample`, `sampler.capacityMu`), comes fully charged and takes FE from other mods' chargers.
- Lab hub (`maxtech_farms:lab_hub`): a nutrient tank (`hub.tankCapacity`, 16 buckets), 27 output slots other mods
  empty, an MU store (`hub.energyCapacity`) charged by FE at Lib's rate and by a fuel slot that burns any furnace fuel
  at its burn time (`hub.fuelMuPerTick`), and a sampler charging slot (`hub.samplerChargeMuPerTick`; use a sampler on
  the hub to put it in, sneak-use with an empty hand to take it out). A burnt fuel's remainder (the
  empty bucket of lava) goes into the output slots. It drops with everything it holds, with any tool and in
  explosions. Its tank and slots are Lib's inventories. Only an empty hand opens its screen; any other held item
  (lab tubes, a fluid port, any block) is placed or used as usual. The screen: tank (bucket clicks fill and drain
  it), MU bar, fuel slot and flame, sampler slot and its charge (shown while a sampler is in), the output and a
  status line.
- Lab tube (`maxtech_farms:lab_tube`): a Lib conduit (dyes and facades work) that joins one lab hub, its fluid
  ports and later the specimen blocks into a lab network carrying nutrient, MU and output. A lab takes one hub: a
  hub placed on tubes that already have a running hub stays idle and says so (it still burns fuel into its own store).
  The lowest hub (y, then x, then z) runs the lab only when no hub runs it yet, as after a restart, or when two labs
  with a running hub each are joined. A hub beside two separate lab networks runs only the first that took it; the
  other has no hub (a misconfiguration), and when the first lets it go it no longer counts as running there. The hub's
  MU store is the lab's energy buffer. Tubes are cyan glass with gunmetal borders and show the hub tank's fluid and
  level (in quarters) flowing from the hub along the tubes. The borders are a raised gunmetal frame of 1 px bars on
  every edge, the glass between them, flush.
- Lab fluid port (`maxtech_farms:fluid_port`): pipes and pumps push fluid into the lab hub's tank through it; it never
  pulls or gives fluid back.
- Creative tab "MaxTech Farms" with the lab hub, fluid port, lab tube and sampler; they are no longer listed in the
  vanilla tabs.

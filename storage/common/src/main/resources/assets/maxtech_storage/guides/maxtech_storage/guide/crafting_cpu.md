---
navigation:
  title: Crafting CPU
  icon: maxtech_storage:crafting_cpu_tier_1
  position: 110
item_ids:
  - maxtech_storage:crafting_cpu_tier_1
  - maxtech_storage:crafting_cpu_tier_2
  - maxtech_storage:crafting_cpu_tier_3
  - maxtech_storage:crafting_cpu_storage
  - maxtech_storage:crafting_cpu_lane
  - maxtech_storage:crafting_cpu_cache
  - maxtech_storage:crafting_cpu_co_processor_basic
  - maxtech_storage:crafting_cpu_co_processor_advanced
  - maxtech_storage:crafting_cpu_co_processor_elite
---

# Crafting CPU

A crafting CPU runs [crafting jobs](crafting_requests.md). Put a <ItemLink id="maxtech_storage:crafting_cpu_tier_1" />
on the network and touch it with part blocks, in any shape. Each core runs one job at a time; two cores sharing parts
conflict and neither runs. At most <Config key="crafting.cpu.maxParts" /> parts count; more join no CPU and stay
idle.

<GameScene zoom="3" interactive={true}>
<ImportStructure src="crafting_cpu.nbt" />
<DiamondAnnotation pos="2.5 1 1.5" color="#ff00e5ff">
Core, on the cable
</DiamondAnnotation>
<DiamondAnnotation pos="2.5 0.5 0" color="#ff00e5ff">
Storage
</DiamondAnnotation>
<DiamondAnnotation pos="3.5 1.5 0" color="#ff00e5ff">
Lane
</DiamondAnnotation>
<DiamondAnnotation pos="4 0.5 1.5" color="#ff00e5ff">
Cache
</DiamondAnnotation>
</GameScene>

<RecipeFor id="maxtech_storage:crafting_cpu_tier_1" />

- <ItemLink id="maxtech_storage:crafting_cpu_storage" /> adds job steps.
- <ItemLink id="maxtech_storage:crafting_cpu_lane" /> adds lanes (steps waiting on machines at once).
- <ItemLink id="maxtech_storage:crafting_cpu_cache" /> adds crafts per dispatch.
- Co-processors add lanes past the tier's cap: <ItemLink id="maxtech_storage:crafting_cpu_co_processor_basic" /> 1,
  <ItemLink id="maxtech_storage:crafting_cpu_co_processor_advanced" /> 4,
  <ItemLink id="maxtech_storage:crafting_cpu_co_processor_elite" /> 16, up to 64 per CPU.

Tiers 2 and 3, and advanced and elite co-processors, need [research](research.md). Hold a part near a CPU to see where it fits.

A job takes the smallest free CPU that fits. It sends steps to the [Recipe Book's workers](recipe_library.md#workers) and keeps
what later steps need; finished outputs go to storage as each batch arrives. Active lanes cost MU; an idle CPU costs nothing, and without power it waits. If
something is missing the job turns partial and resumes when the items arrive.

Right-click the core, or any part of a formed CPU, to watch its job: a tree or list of steps with done/total, what each waits for, the time so far and
a rough time left. A Recipe Book step names how its workers are doing ("2 of 5 busy"); hover it for the stuck ones,
where they are and why. Anyone with access to the network can open it; cancelling follows the crafting terminal's rule.

A cancelled job's leftovers go back to storage. Items storage has no room for drop; fluids stay in the CPU, which stays
busy until storage has room. Breaking the core then puts them in the controller's recovery bin.

<RecipeFor id="maxtech_storage:crafting_cpu_storage" />

<RecipeFor id="maxtech_storage:crafting_cpu_lane" />

<RecipeFor id="maxtech_storage:crafting_cpu_cache" />

<RecipeFor id="maxtech_storage:crafting_cpu_co_processor_basic" />

<RecipeFor id="maxtech_storage:crafting_cpu_co_processor_advanced" />

<RecipeFor id="maxtech_storage:crafting_cpu_co_processor_elite" />

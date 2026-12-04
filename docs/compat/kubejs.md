# KubeJS

Storage ships a KubeJS plugin (`compat.kubejs`). KubeJS is optional: Storage loads the plugin only when KubeJS is
installed (it is found through `kubejs.plugins.txt`, which nothing else reads). Tested with KubeJS 2101.7.2 on
Minecraft 1.21.1; the mods.toml range is `[2101.7.2-build.381,)`.

## Machine recipes

The lithograph, fabricator and assembler each have a recipe type with a schema, so scripts can add, replace and remove
their recipes. The keys follow the JSON fields: `outputs`, `inputs`, `energy_per_tick`, `duration`, and the optional
`mode` and `research` (set with builder methods). The serializer validates the result like a datapack recipe.

```js
// kubejs/server_scripts/maxtech.js
ServerEvents.recipes(event => {
  event.recipes.maxtech_storage.lithograph(
    ['minecraft:diamond'],             // outputs
    ['minecraft:quartz'],                  // inputs
    40,                                    // energy_per_tick (FE)
    100                                    // duration (ticks)
  ).mode('print').id('mypack:lithograph/quartz')

  event.remove({ type: 'maxtech_storage:assembler', id: 'maxtech_storage:assembler/advanced_io_processor' })
})
```

The fuel generator has no recipe type (it burns vanilla fuel). The `component_copying` crafting recipe is a special
shapeless recipe that copies data from an input to its output; it needs no schema.

## Logic events

`MaxtechLogicEvents` belongs to Lib's KubeJS plugin, since the logic engine is Lib's: its `registerNodeTypes` adds
script node types that every logic host runs, whichever mod it comes from. Storage adds `notice` and `ruleRan` to the
same group, so scripts use one group name. See the guide's logic pages.

## Crafting, Recipe Book and research events

`MaxtechStorageEvents` (Storage) and `MaxtechLibEvents` (Lib) carry plain values: ids as strings, UUIDs, numbers.
Handlers run on the server thread inside the change, so a slow script stalls the tick; keep them short.

| Event | Side | Cancellable | When |
|---|---|---|---|
| `MaxtechStorageEvents.craftingJobStarted` | server | yes | a job is about to be queued; cancelling refuses it before anything is stored or taken from storage |
| `MaxtechStorageEvents.craftingJobFinished` | server | no | a job ended `done`, or `partial` with something missing |
| `MaxtechStorageEvents.craftingJobCancelled` | server | no | a job was cancelled (`cancelledBy` is the player, or null) |
| `MaxtechStorageEvents.recipeBookChanged` | server | yes | a Recipe Book is about to make a change: `added`, `edited`, `enabled`, `disabled`, `removed` |
| `MaxtechStorageEvents.registerRecipeMappings` | startup | no | add `block -> recipe type` pairs for auto-detection |
| `MaxtechLibEvents.researchCompleted` | server | no | a team completed a research entry |

Job events have `job`, `state`, `requester`, `team`, `dimension` and `outputs` (each with `id`, `type`, `amount`).
`recipeBookChanged` has `library`, `change`, `recipe`, `source` (`manual`, `detected`, `recorded`), `enabled`, `team`
and `outputs`. Enabling a detected recipe adds it (`added`); disabling one removes it (`removed`). `team` is a Lib team
id: the requester's for a job, else the network owner's.

```js
// kubejs/server_scripts/crafting.js
MaxtechStorageEvents.craftingJobStarted(event => {
  if (event.outputs.some(o => o.id == 'minecraft:tnt')) event.cancel()
})
MaxtechLibEvents.researchCompleted(event => console.info(`${event.team} finished ${event.entry}`))

// kubejs/startup_scripts/detect.js
MaxtechStorageEvents.registerRecipeMappings(event => {
  event.add('mymod:kiln', 'mymod:firing')
})
```

Script mappings merge with the datapack map (`data/<ns>/maxtech_storage/worker_recipe_types/*.json`): a script entry
adds its recipe type to the block's list, also when a pack file replaced or emptied that list.

## Trying it in the dev client

`./gradlew :storage:neoforge:runClient -PwithKubeJs=true` (`-PwithKubeJS=true` works too) adds KubeJS, Rhino and Better
Advanced Tooltips to the dev runs. They are never bundled, and datagen never loads them.

## GameTests

`./gradlew :storage:neoforge:runGameTestServer -PwithKubeJs=true -Pgametest='maxtech_storage:kubejs_*'` runs the
`kubejs_*` GameTests with the real KubeJS; CI runs them in the `gametests (kubejs)` job. The run copies the scripts in
`storage/neoforge/src/gametest/kubejs/` into its game folder first. Their listeners report to the test class
`KubeJsProbe` through `Java.loadClass`, and cancel only what the tests ask for, so the rest of Storage's suite can run
with KubeJS loaded too.

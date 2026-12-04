// Server script of the kubejs_* GameTests (-PwithKubeJs=true). Each listener tells KubeJsProbe what it heard; the
// cancelling ones refuse only what the tests ask for (a 12-stick job, a recipe making dragon eggs), so other tests run
// as without scripts.
const Probe = Java.loadClass('dev.silencebound.maxtech.storage.neoforge.gametest.KubeJsProbe')

MaxtechLogicEvents.ruleRan(event => Probe.heard(`ran:${event.rule}`))
MaxtechLogicEvents.notice(event => Probe.heard(`notice:${event.rule}:${event.text}`))

MaxtechStorageEvents.craftingJobStarted(event => {
  const out = event.outputs[0]
  Probe.heard(`job ${event.state}:${out.id}:${out.amount}`)
  if (out.id == 'minecraft:stick' && out.amount == 12) event.cancel()
})
MaxtechStorageEvents.craftingJobFinished(event => {
  const out = event.outputs[0]
  Probe.heard(`job ${event.state}:${out.id}:${out.amount}`)
})
MaxtechStorageEvents.recipeBookChanged(event => {
  const egg = event.outputs.some(o => o.id == 'minecraft:dragon_egg')
  Probe.heard(`book ${event.change}:${event.recipe}:${egg}`)
  if (egg) event.cancel()
})

MaxtechLibEvents.researchCompleted(event => Probe.heard(`research:${event.tree}:${event.entry}:${event.team}`))

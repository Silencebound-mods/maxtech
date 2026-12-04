// Startup script of the kubejs_* GameTests (-PwithKubeJs=true); the run copies src/gametest/kubejs into its game folder.
// A script node type: its first trigger passes on, its second throws (the rule pauses with the script's message).
MaxtechLogicEvents.registerNodeTypes(event => {
  event.create('kjs_gametest:relay')
    .name('Relay')
    .memory(1)
    .cost(3)
    .input('in', 'event')
    .output('out', 'event')
    .evaluate(ctx => {
      if (!ctx.fired('in')) return
      ctx.setMemory(0, ctx.memory(0) + 1)
      if (ctx.memory(0) >= 2) throw 'second trigger'
      ctx.fire('out')
    })
})

MaxtechStorageEvents.registerRecipeMappings(event => {
  event.add('minecraft:smoker', 'minecraft:campfire_cooking')
})

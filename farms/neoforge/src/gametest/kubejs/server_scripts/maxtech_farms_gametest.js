// Server script of Farms' kubejs_* GameTests (-PwithKubeJs=true). It does what a pack does: grants a Farms research
// entry from a script with the grant command, and listens for completions in Farms' tree.
const Probe = Java.loadClass('dev.silencebound.maxtech.farms.neoforge.gametest.KubeJsProbe')

MaxtechLibEvents.researchCompleted(event => {
  if (event.tree == 'maxtech_farms:research') Probe.heard(`research:${event.entry}:${event.team}`)
})

// `/farms_gametest_grant` stands in for a quest reward or any other script trigger that runs the grant command.
ServerEvents.commandRegistry(event => {
  const { commands: Commands } = event
  event.register(Commands.literal('farms_gametest_grant').executes(ctx => {
    ctx.source.server.runCommandSilent(
      'maxtech research grant kjs_farmer maxtech_farms:research maxtech_farms:mobs/speed_3')
    return 1
  }))
})

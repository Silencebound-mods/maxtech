# Writing showcase stations

How a mod puts its stations into Lib's showcase (`lib.api.showcase`, experimental since Lib 0.37.0). Lib's example
station is `ShowcaseExample` in Lib's GameTest source set; `ShowcaseGameTests` (`showcase_*`) cover the framework.

## Registering

During the mod's construction, register each area, then its stations, with `Showcases`:

- `new ShowcaseArea(id, title, FloorColor)`: one per group of stations (crafting, networks); the menu lists stations by
  area and the hall gives each area its own rows of pads in its floor colour.
- `ShowcaseStation.builder(id, area)`: `version` (raise it whenever the station or its checklist changes; players see
  it as new again and the pad is rebuilt on the next visit), `title`, `line` (one line under the title on the sign),
  `requires` (optional mods; the station is hidden without them, its pad stays reserved), `step` per checklist line
  (`ChecklistStep.of` for steps a person judges, `checked` with a `StepCheck` for the smoke test), `items`, one or two
  `camera` spots, then `build(script)`.

Texts are translatable components with lines in the mod's language provider.

## Layout rules

Every station uses the same pad (`PadTemplate`, 15 by 15, height 8), so stations look planned and alike:

- The front is the north edge, on the walkway. Lib puts the sign (title, line, version) and the checklist post (a
  lectern) there; the player arrives at the front centre, between them, looking in.
- Controls (terminals, screens, levers) go front centre (`PadZone.CONTROLS`), inputs on the player's left
  (`INPUTS`, east), outputs on the right (`OUTPUTS`, west), machinery on the raised platform at the back (`MACHINERY`)
  and cables in the floor (`FLOOR`). Under the machinery, cables run in the platform itself (`PLATFORM`, since Lib
  0.38.0): swap platform blocks for cables so the machinery joins the floor's cables below. Leave no hole in it.
- Place blocks with `StationPad.place(zone, dx, dy, dz, state)`; it refuses positions outside the zone.
- Mark what each checklist step is about with `StationPad.marker(step, zone, dx, dz)`: a numbered marker on the floor
  next to it.
- Show inputs in item frames (`StationPad.itemFrame`) instead of loose chests.
- Nothing leaves the pad: the walkway around it, the space above its height and everything below its floor stay
  empty. Reset and Build clear the pad and its walkway at every height, so a spill does not outlive a rebuild.

Add a GameTest per station that asserts `Showcases.checkLayout(server, id)` is empty: it builds the station and checks
the pad, the walkway, the platform (no holes), the sign, the post and the markers. A marker in a chunk whose entities are not loaded
(a far pad nobody stands at) is checked for its place only, not for its text display.

## Smoke test

`StepCheck.check(pad, ticks)` answers `StepResult.pass()`, `fail(reason)` or `waiting()`; a waiting check runs again
each tick for up to `StepCheck.TIMEOUT_TICKS`. The smoke test keeps the pad loaded and the level ticking while
it runs, so block entities load and networks form with nobody in the showroom. The reason says what was found instead of what was expected
("Expected 64 channels, found 32"). The smoke test builds each station fresh before its checks.

## Alias commands

A mod may keep its own commands for its stations; they check `Showcases.allowed(player)` and then call
`Showcases.visit`, `reset`, `openMenu` or `leave`.

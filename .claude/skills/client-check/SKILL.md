---
name: client-check
description: Checking a change in a running dev client - starting runClient, the showcase stations and screenshot scenes, taking and reading screenshots, and turning facts marked "not yet seen in a running client" into checked ones. Use for any change to models, rendering, screens, widgets, overlays or sounds, before a release, and when the owner asks to see something in game.
---

# Checking things in a running client

GameTests run a server only, so models, block entity renderers, screens, widgets, overlays and the guide are never
drawn in CI. Facts about them in `neoforge-1-21-1/SKILL.md` and `storage-facts.md` say "not yet seen in a running
client" until someone looks: `rg -n "not yet seen in a|not run in a client" .claude/skills` lists them.

## Automatic screenshots (check visuals yourself first)

```
./gradlew :lib:neoforge:runScreenshots -Pscene=pipes        # also toolkit; Farms: labtubes; Storage: a station id
```

Not in main on 1.21.1: `runScreenshots` (and its scenes) was left out of #152 and returns later. Until then use
`runClient` and the showcase stations below, and ask the owner to look.

A dev client opens a window, creates a fresh flat world (no title or first-start screen), builds the scene, takes
each shot and quits: about 25 s after the first build, all on one Gradle call (run it in the foreground or in the
background and wait for it). Then read every `runs/<mod>-neoforge/screenshots/auto/<scene>/<shot>.png` with the Read
tool. The log lines start with `[screenshots]`; the last one says how many shots were saved (`grep '\[screenshots\]'`
on the output), and an unknown scene lists the known ones. The run's game directory is
`runs/<mod>-neoforge/screenshots` (its own options, world and `logs/latest.log`), so it never touches the owner's
`runClient` world. `-Pscreenshots.width=1920 -Pscreenshots.height=1080` change the window (default 1280x720; a Retina
Mac saves twice that). Do this before asking the owner to look; ask only for what shots can't show (feel, sound,
animation over time).

Scenes are dev-only code in each mod's GameTest source set (`LibScreenshotScenes`, `FarmsScreenshotScenes`,
`StorageScreenshotScenes`); the harness (`ScreenshotHarness`, `ScreenshotScene`) lives in
`lib/neoforge/src/screenshots/java` and is compiled into every mod's GameTest source set, never into a jar. A scene is a
few lines:

```java
ScreenshotScene.of("name", level -> /* build at FLOOR (y -60) near 0, 0, on the server thread */)
        .shot("overview", x, y, z, yaw, pitch)              // eye position; yaw 0 looks south, pitch 90 down
        .menu("screen", x, y, z, yaw, pitch, blockPos, ScreenshotScene.clickWidgetOfClass("TabButton"));
```

Add it to the mod's `install(List.of(...))`. A menu shot stands the player (creative) at the pose, uses the block like
a right click and runs the action on the open screen (`screen -> {}` for none); the pose must be within reach.

## Starting the client

```
./gradlew :storage:neoforge:runClient            # optional-mod flags (-PwithAe2 etc.) return with compat
```

Run it in the background; the first start takes a few minutes. The game window needs a person (or computer use, if
the owner turned it on for the session) to create a world and type commands. Use a creative world; the screenshot
world and its seed are in `docs/release/screenshots.md`.

## Building something to look at (dev runs only)

- `/maxtech showcase` (or the showcase key, K) opens the showcase menu: every station of every mod in a showroom
  dimension, with Build/Go to, a checklist per pad, Give items, Reset, a smoke test and screenshot mode with the
  station's camera spots. `/maxtech showcase goto|build|reset|test <station>` do the same from chat; the old
  `/maxtech_storage showcase <station>` names are aliases. Ops and players in creative only.
- `/maxtech_storage scene place|save|view <scene>` places, saves and frames the five release scenes.
- A station for a new feature goes in `storage.showcase` (the area's `*Stations` class, on the pad template of
  `docs/api/showcase.md`) with the feature, so the next check needs one menu click.

## Reading the result

- Read the screenshots with the Read tool (it shows images) and compare with what the change should draw: textures
  and models, lighting and layers, text fitting its box, nothing drawn through walls that shouldn't be.
- Flicker where two surfaces meet is z-fighting: the model or renderer overlap tests should have caught it, so add the
  case to them and separate the faces (`docs/design-principles.md`, "No z-fighting").
- Screens and widgets need the menu open; take those with F2 in game (they land in the same folder) or ask the owner.
- Check the log too: `runs/storage-neoforge/client/logs/latest.log` for missing textures or models ("Missing", "Unable
  to load model"), lang keys shown raw, and exceptions from our packages.
- Screenshots stay under `runs/` (ignored). Only the release shots in `docs/release/screenshots.md` go anywhere, and
  the owner takes and publishes those; check every frame for private details first.

## After checking

- Fact held: change its marker to say it was seen and when ("seen in a client 2026-11-26"). Fact wrong: fix it, fix
  the code, and add a test where one can catch it (model and lang checks run in datagen and GameTests).
- Say in the PR what you checked in the client and what you couldn't (a screen nobody opened is still unchecked).

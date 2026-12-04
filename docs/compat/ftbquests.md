# FTB Quests

Storage adds two task types and one reward type to FTB Quests (`compat.ftbquests`), registered only when FTB Quests is
installed. Compiled against FTB Quests 2101.1.39 and FTB Library 2101.1.40 for Minecraft 1.21.1; the mods.toml range is
`[2101.1.39,)`. FTB's mods are All Rights Reserved: compiled against only, never bundled.

| Type | Id | Settings | Done when |
|---|---|---|---|
| Task | `maxtech_storage:network_stock` | `resource` (item or fluid id), `fluid`, `count` | the quest team's networks hold `count` of the item (or mB of the fluid) together |
| Task | `maxtech_storage:research` | `research` (entry id) | the quest team has completed the research entry, in any MaxTech research tree |
| Reward | `maxtech_storage:research` | `research` (entry id) | grants the entry to the claiming player's team, skipping what it requires |

Teams: FTB Quests keeps progress per FTB team, Storage and Lib per Lib team. With FTB Teams (which FTB Quests needs),
a party is the same team in both; a player in no party is on their own team. The network task sums every network
whose owner is on the team, in every dimension, from the networks' own storage (a subnet view is not counted twice).
Item components are not looked at.

Nothing polls. A change in a network's contents marks the team and resource when a task tracks that resource; each mark
is checked at most once a second per team and resource. Tasks are also checked when a team member logs in, so a team
that already holds enough when its quest unlocks completes the task at the next change or login.

## Trying it in the dev client

`./gradlew :storage:neoforge:runClient -PwithFtbQuests=true` adds FTB Quests and what it needs (FTB Library, FTB Teams,
Architectury) to the dev runs; never GameTest, datagen or the jar. The GameTests check the task logic through
`QuestProgress`'s sink instead.

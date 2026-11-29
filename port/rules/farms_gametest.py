"""Farms' GameTests on 1.21.1 (port/farms-errors.md): the 26.1 apis they use beyond what Storage's GameTest rules
(farms_shared.py) move. Checked against Minecraft 1.21.1's and NeoForge 21.1.268's sources.
"""

import re

from framework import ImportMove, Regex

GT = ("farms/neoforge/src/gametest/java/**/*.java",)

RULES = [
    # 26.1 moved the zombie into monster.zombie
    ImportMove("net.minecraft.world.entity.monster.zombie.Zombie", "net.minecraft.world.entity.monster.Zombie",
               files=GT),
    # 1.21.1's EntityType.create(Level) has no spawn reason
    Regex(r"(\.create\(helper\.getLevel\(\)), EntitySpawnReason\.\w+\)", r"\1)", files=GT),
    Regex(r"^import net\.minecraft\.world\.entity\.EntitySpawnReason;\n", "", scope="all", flags=re.MULTILINE,
          files=GT),
    # 26.1's InteractionResult is a sealed interface of records; 1.21.1's an enum
    Regex(r"\b(\w+) instanceof InteractionResult\.Pass\b", r"\1 == InteractionResult.PASS", files=GT),
    # NBT: CompoundTag.keySet() is getAllKeys(); StringTag.value() is getAsString()
    Regex(r"\btag\.keySet\(\)", "tag.getAllKeys()", files=GT),
    Regex(r"\bstring\.value\(\)", "string.getAsString()", files=GT),
    # 26.1 has a boat type per wood; 1.21.1 one BOAT with a variant
    Regex(r"\bEntityType\.OAK_BOAT\b", "EntityType.BOAT", files=GT),
    # 26.1's ServerModLoader.isGameTestServer() is NeoForge 21.1's GameTestHooks.isGametestServer()
    Regex(r"\bServerModLoader\.isGameTestServer\(\)", "GameTestHooks.isGametestServer()", files=GT),
    ImportMove("net.neoforged.neoforge.server.loading.ServerModLoader", "net.neoforged.neoforge.gametest.GameTestHooks",
               files=GT),
]

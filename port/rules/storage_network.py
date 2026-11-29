"""Storage's network area on 1.21.1 (port/storage-errors.md, step 2): network, cables, controller, signal, p2p.

File-scoped rules for what storage_api.py's Storage-wide moves leave. Each fact is checked against Minecraft 1.21.1's
and NeoForge 21.1.268's sources.
"""

import re

from framework import Regex

S = "storage/common/src/main/java/dev/silencebound/maxtech/storage/"
_RESULTS = "dev.silencebound.maxtech.storage.shim.ItemResults"
_SAVING = "dev.silencebound.maxtech.lib.shim.saving"
_CABLE = (S + "cable/StorageCableBlock.java",)
_CONTROLLER = (S + "controller/ControllerBlockEntity.java",)
_NAMES = (S + "controller/module/SecurityMenu.java", S + "controller/recorder/RecordsView.java",
          S + "crafting/job/JobNotices.java")

RULES = [
    # Linking helpers shared with Item.useOn return an InteractionResult; useItemOn wants 1.21.1's item result
    Regex(r"return (P2PLinkerItem|AntennaLinking)\.use\(([^;]*)\);", rf"return {_RESULTS}.item(\1.use(\2));",
          files=(S + "p2p/P2PPart.java", S + "p2p/P2PBlock.java", S + "signal/AntennaBlock.java",
                 S + "controller/module/ServiceDeviceBlock.java")),
    # StorageCableBlock: Lib's wrench hook returns an InteractionResult, a part's useItemOn an item result
    Regex(r"return wrenched;", f"return {_RESULTS}.item(wrenched);", files=_CABLE),
    Regex(r"InteractionResult result = part\.useItemOn\(player\.getMainHandItem\(\), player, InteractionHand\.MAIN_HAND\);"
          r"(\s*//[^\n]*\n\s*)return result instanceof InteractionResult\.TryEmptyHandInteraction \? "
          r"InteractionResult\.SUCCESS : result;",
          r"ItemInteractionResult result = part.useItemOn(player.getMainHandItem(), player, InteractionHand.MAIN_HAND);"
          r"\1return result == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION ? InteractionResult.SUCCESS"
          r" : result.result();", scope="all", files=_CABLE),
    # NeoForge 21.1's onDestroyedByPlayer has no tool stack; its player-aware pick block takes the hit result
    Regex(r"Player player, ItemStack toolStack,(\s*)boolean willHarvest", r"Player player,\1boolean willHarvest",
          files=_CABLE),
    Regex(r"super\.onDestroyedByPlayer\(state, level, pos, player, toolStack, willHarvest, fluid\)",
          "super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid)", files=_CABLE),
    Regex(r"public ItemStack getCloneItemStack\(LevelReader level, BlockPos pos, BlockState state, boolean includeData,"
          r"\s*Player player\)",
          "public ItemStack getCloneItemStack(BlockState state, net.minecraft.world.phys.HitResult portTarget,\n"
          "            LevelReader level, BlockPos pos, Player player)", files=_CABLE),
    Regex(r"super\.getCloneItemStack\(level, pos, state, includeData, player\)",
          "super.getCloneItemStack(state, portTarget, level, pos, player)", files=_CABLE),
    # NetworkPick: the player-aware pick block (1.21.1 takes the hit, 26.1 an includeData flag); the held slot packet
    Regex(r"state\.getCloneItemStack\(pos, level, false, player\)",
          "state.getCloneItemStack(new net.minecraft.world.phys.BlockHitResult(pos.getCenter(), "
          "net.minecraft.core.Direction.UP, pos, false), level, pos, player)", files=(S + "signal/NetworkPick.java",)),
    Regex(r"\bClientboundSetHeldSlotPacket\b", "ClientboundSetCarriedItemPacket", files=(S + "signal/NetworkPick.java",)),
    # ControllerBlockEntity: NeoForge 21.1's update hooks take the tag and the registries
    Regex(r"public void handleUpdateTag\(ValueInput input\) \{",
          "public void handleUpdateTag(net.minecraft.nbt.CompoundTag portTag,\n"
          "            net.minecraft.core.HolderLookup.Provider portRegistries) {\n"
          f"        ValueInput input = {_SAVING}.TagValueInput.create({_SAVING}.PortSaving.reporter(this), "
          "portRegistries, portTag);", files=_CONTROLLER),
    Regex(r"public void onDataPacket\(Connection connection, ValueInput input\) \{",
          "public void onDataPacket(Connection connection,\n"
          "            net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket portPacket,\n"
          "            net.minecraft.core.HolderLookup.Provider portRegistries) {\n"
          f"        ValueInput input = {_SAVING}.TagValueInput.create({_SAVING}.PortSaving.reporter(this), "
          "portRegistries, portPacket.getTag());", files=_CONTROLLER),
    # The server's name cache: 26.1's services().nameToIdCache() of NameAndId is 1.21.1's profile cache of GameProfile,
    # which the GameTest server lacks (shim/NameCache)
    Regex(r"([\w.]+(?:\(\))?)\.services\(\)\.nameToIdCache\(\)", r"dev.silencebound.maxtech.storage.shim.NameCache.of(\1)",
          files=_NAMES),
    Regex(r"^import net\.minecraft\.server\.players\.(NameAndId|UserNameToIdResolver);\n", "", scope="all",
          flags=re.MULTILINE, files=_NAMES),
    Regex(r"\bNameAndId::name\b", "com.mojang.authlib.GameProfile::getName", files=_NAMES),
    Regex(r"\bOptional<NameAndId>", "Optional<com.mojang.authlib.GameProfile>", files=_NAMES),
    Regex(r"\bUserNameToIdResolver\b", "dev.silencebound.maxtech.storage.shim.NameCache", files=_NAMES),
    Regex(r"found\.get\(\)\.id\(\), found\.get\(\)\.name\(\)", "found.get().getId(), found.get().getName()",
          files=_NAMES),
    Regex(r"cached\.get\(\)\.name\(\)", "cached.get().getName()", files=_NAMES),
]

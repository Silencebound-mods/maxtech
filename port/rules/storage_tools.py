"""Storage's tools area on 1.21.1 (port/storage-errors.md, step 2): gadgets, tablets, blueprints, goggles.

Each fact is checked against Minecraft 1.21.1's and NeoForge 21.1.268's sources.
"""

from framework import Regex

S = "storage/common/src/main/java/dev/silencebound/maxtech/storage/"
_GOGGLES = (S + "tool/goggles/NetworkGogglesItem.java",)

RULES = [
    # 26.1's equippable component (worn on the head, equipped by use); 1.21.1's Equipable interface and its swap
    Regex(r"properties\.stacksTo\(1\)\.equippable\(EquipmentSlot\.HEAD\)", "properties.stacksTo(1)", files=_GOGGLES),
    Regex(r"public final class NetworkGogglesItem extends Item \{",
          "public final class NetworkGogglesItem extends Item implements net.minecraft.world.item.Equipable {\n"
          "    @Override\n"
          "    public EquipmentSlot getEquipmentSlot() {\n"
          "        return EquipmentSlot.HEAD;\n"
          "    }\n\n"
          "    @Override\n"
          "    public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level,\n"
          "            net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {\n"
          "        return swapWithEquipmentSlot(this, level, player, hand);\n"
          "    }\n", files=_GOGGLES),
]
